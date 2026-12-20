package main

import (
	"crypto/rand"
	"errors"
	"math/big"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/isaiahscape/shift/backend/clock"
)

const (
	// 34-character alphabet excluding ambiguous O and I.
	irohCodeAlphabet          = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"
	irohCodeLength            = 6
	irohCodeTTL               = 2 * time.Hour
	irohCodeMaxEntries        = 5000
	irohCodeGenAttempts       = 64
	irohMaxFieldLen           = 128
	irohMaxRelayURLLen        = 256
	irohRegisterRatePerMinute = 20
	irohLookupRatePerMinute   = 60
	irohRateLimitMaxIPs       = 10000
)

var (
	errIrohCodeInUse     = errors.New("code already in use")
	errIrohStoreFull     = errors.New("code store is full")
	errIrohCodeGenFailed = errors.New("failed to allocate unique code")

	irohCodes           = newIrohCodeStore(irohCodeTTL, irohCodeMaxEntries, clock.NowMs)
	irohRegisterLimiter = newIPRateLimiter(time.Minute, irohRegisterRatePerMinute, irohRateLimitMaxIPs)
	irohLookupLimiter   = newIPRateLimiter(time.Minute, irohLookupRatePerMinute, irohRateLimitMaxIPs)
)

type irohCodeEntry struct {
	Code        string `json:"code"`
	NodeID      string `json:"nodeId"`
	RelayURL    string `json:"relayUrl,omitempty"`
	Token       string `json:"token"`
	ExpiresAtMs int64  `json:"expiresAtMs"`
}

type irohRegisterRequest struct {
	NodeID   string `json:"nodeId"`
	RelayURL string `json:"relayUrl,omitempty"`
	Token    string `json:"token"`
	Code     string `json:"code,omitempty"`
}

type irohCodeStore struct {
	mu         sync.Mutex
	entries    map[string]irohCodeEntry
	ttl        time.Duration
	maxEntries int
	nowMs      func() int64
}

func newIrohCodeStore(ttl time.Duration, maxEntries int, nowMs func() int64) *irohCodeStore {
	if nowMs == nil {
		nowMs = clock.NowMs
	}
	return &irohCodeStore{
		entries:    make(map[string]irohCodeEntry),
		ttl:        ttl,
		maxEntries: maxEntries,
		nowMs:      nowMs,
	}
}

func (s *irohCodeStore) sweepLocked(now int64) {
	for code, entry := range s.entries {
		if now >= entry.ExpiresAtMs {
			delete(s.entries, code)
		}
	}
}

func (s *irohCodeStore) register(nodeID, relayURL, token, requestedCode string) (irohCodeEntry, error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	now := s.nowMs()
	s.sweepLocked(now)
	expiresAtMs := now + s.ttl.Milliseconds()

	if requestedCode != "" {
		if existing, exists := s.entries[requestedCode]; exists {
			if existing.NodeID != nodeID {
				return irohCodeEntry{}, errIrohCodeInUse
			}
		} else if s.maxEntries > 0 && len(s.entries) >= s.maxEntries {
			return irohCodeEntry{}, errIrohStoreFull
		}
		entry := irohCodeEntry{
			Code:        requestedCode,
			NodeID:      nodeID,
			RelayURL:    relayURL,
			Token:       token,
			ExpiresAtMs: expiresAtMs,
		}
		s.entries[requestedCode] = entry
		return entry, nil
	}

	if s.maxEntries > 0 && len(s.entries) >= s.maxEntries {
		return irohCodeEntry{}, errIrohStoreFull
	}

	for i := 0; i < irohCodeGenAttempts; i++ {
		code, err := generateIrohCode()
		if err != nil {
			return irohCodeEntry{}, err
		}
		if _, exists := s.entries[code]; !exists {
			entry := irohCodeEntry{
				Code:        code,
				NodeID:      nodeID,
				RelayURL:    relayURL,
				Token:       token,
				ExpiresAtMs: expiresAtMs,
			}
			s.entries[code] = entry
			return entry, nil
		}
	}
	return irohCodeEntry{}, errIrohCodeGenFailed
}

func (s *irohCodeStore) get(code string) (irohCodeEntry, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()

	entry, exists := s.entries[code]
	if !exists {
		return irohCodeEntry{}, false
	}
	if s.nowMs() >= entry.ExpiresAtMs {
		delete(s.entries, code)
		return irohCodeEntry{}, false
	}
	return entry, true
}

func normalizeIrohCode(raw string) string {
	return strings.ToUpper(strings.TrimSpace(raw))
}

func isValidIrohCode(code string) bool {
	if len(code) != irohCodeLength {
		return false
	}
	for i := 0; i < len(code); i++ {
		if strings.IndexByte(irohCodeAlphabet, code[i]) < 0 {
			return false
		}
	}
	return true
}

func generateIrohCode() (string, error) {
	var buf [irohCodeLength]byte
	alphaLen := big.NewInt(int64(len(irohCodeAlphabet)))
	for i := range buf {
		idx, err := rand.Int(rand.Reader, alphaLen)
		if err != nil {
			return "", err
		}
		buf[i] = irohCodeAlphabet[idx.Int64()]
	}
	return string(buf[:]), nil
}

func validateRelayURL(raw string) (string, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", nil
	}
	if len(trimmed) > irohMaxRelayURLLen {
		return "", errors.New("relayUrl must be at most 256 characters")
	}
	if strings.ContainsAny(trimmed, " \t\r\n") {
		return "", errors.New("relayUrl must not contain whitespace")
	}
	parsed, err := url.Parse(trimmed)
	if err != nil || (parsed.Scheme != "https" && parsed.Scheme != "http") || parsed.Host == "" || parsed.Hostname() == "" || parsed.User != nil {
		return "", errors.New("relayUrl must be a valid http:// or https:// URL with a host")
	}
	return trimmed, nil
}

func handleRegisterIrohCode(w http.ResponseWriter, r *http.Request) {
	if !irohRegisterLimiter.Allow(clientIP(r)) {
		jsonError(w, http.StatusTooManyRequests, "rate_limited", "Too many code registrations from this address.")
		return
	}

	var req irohRegisterRequest
	if !decodeJSONBody(w, r, &req) {
		return
	}

	nodeID := strings.TrimSpace(req.NodeID)
	if nodeID == "" || len(nodeID) > irohMaxFieldLen {
		jsonError(w, http.StatusUnprocessableEntity, "invalid_node_id", "nodeId must be non-empty and at most 128 characters.")
		return
	}

	token := strings.TrimSpace(req.Token)
	if token == "" || len(token) > irohMaxFieldLen {
		jsonError(w, http.StatusUnprocessableEntity, "invalid_token", "token must be non-empty and at most 128 characters.")
		return
	}

	relayURL, err := validateRelayURL(req.RelayURL)
	if err != nil {
		jsonError(w, http.StatusUnprocessableEntity, "invalid_relay_url", err.Error())
		return
	}

	requestedCode := normalizeIrohCode(req.Code)
	if requestedCode != "" && !isValidIrohCode(requestedCode) {
		jsonError(w, http.StatusUnprocessableEntity, "invalid_code", "code must be 6 characters from the valid alphabet.")
		return
	}

	entry, err := irohCodes.register(nodeID, relayURL, token, requestedCode)
	if err != nil {
		switch {
		case errors.Is(err, errIrohCodeInUse):
			jsonError(w, http.StatusConflict, "code_in_use", "That code is already in use.")
		case errors.Is(err, errIrohStoreFull):
			jsonError(w, http.StatusServiceUnavailable, "store_full", "Code registry is temporarily full.")
		default:
			jsonError(w, http.StatusInternalServerError, "server_error", "Failed to register code.")
		}
		return
	}

	w.Header().Set("Cache-Control", "no-store")
	jsonResponse(w, http.StatusCreated, entry)
}

func handleGetIrohCode(w http.ResponseWriter, r *http.Request) {
	if !irohLookupLimiter.Allow(clientIP(r)) {
		jsonError(w, http.StatusTooManyRequests, "rate_limited", "Too many code lookups from this address.")
		return
	}

	code := normalizeIrohCode(r.PathValue("code"))
	if !isValidIrohCode(code) {
		jsonError(w, http.StatusUnprocessableEntity, "invalid_code", "code must be 6 characters from the valid alphabet.")
		return
	}

	entry, ok := irohCodes.get(code)
	if !ok {
		jsonError(w, http.StatusNotFound, "no_such_code", "No active code found.")
		return
	}

	w.Header().Set("Cache-Control", "no-store")
	jsonResponse(w, http.StatusOK, entry)
}
