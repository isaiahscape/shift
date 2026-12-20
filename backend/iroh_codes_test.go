package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func setupIrohTestMux(t *testing.T, ttl time.Duration, maxEntries int, nowMs func() int64) *http.ServeMux {
	t.Helper()
	prevStore := irohCodes
	prevRegLimiter := irohRegisterLimiter
	prevLookupLimiter := irohLookupLimiter

	irohCodes = newIrohCodeStore(ttl, maxEntries, nowMs)
	irohRegisterLimiter = newIPRateLimiter(time.Minute, irohRegisterRatePerMinute, irohRateLimitMaxIPs)
	irohLookupLimiter = newIPRateLimiter(time.Minute, irohLookupRatePerMinute, irohRateLimitMaxIPs)

	t.Cleanup(func() {
		irohCodes = prevStore
		irohRegisterLimiter = prevRegLimiter
		irohLookupLimiter = prevLookupLimiter
	})

	mux := http.NewServeMux()
	mux.HandleFunc("POST /api/iroh-codes", handleRegisterIrohCode)
	mux.HandleFunc("GET /api/iroh-codes/{code}", handleGetIrohCode)
	return mux
}

func doJSONRequest(mux *http.ServeMux, method, target, remoteAddr string, body interface{}) *httptest.ResponseRecorder {
	var reader *bytes.Reader
	if body != nil {
		raw, _ := json.Marshal(body)
		reader = bytes.NewReader(raw)
	} else {
		reader = bytes.NewReader(nil)
	}
	req := httptest.NewRequest(method, target, reader)
	req.RemoteAddr = remoteAddr
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	rec := httptest.NewRecorder()
	mux.ServeHTTP(rec, req)
	return rec
}

func decodeErrorCode(t *testing.T, rec *httptest.ResponseRecorder) string {
	t.Helper()
	var payload map[string]string
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatalf("failed to decode error JSON %q: %v", rec.Body.String(), err)
	}
	return payload["error"]
}

func TestIrohCodesRegisterAndResolveRoundTrip(t *testing.T) {
	var now atomic.Int64
	now.Store(1_700_000_000_000)
	mux := setupIrohTestMux(t, irohCodeTTL, irohCodeMaxEntries, now.Load)

	// Auto-generated code with optional relayUrl.
	regRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.1:1000", map[string]string{
		"nodeId":   "node-alpha-123",
		"relayUrl": "https://relay.example.com",
		"token":    "tok-secret-1",
	})
	if regRec.Code != http.StatusCreated {
		t.Fatalf("expected 201, got %d: %s", regRec.Code, regRec.Body.String())
	}
	if got := regRec.Header().Get("Cache-Control"); got != "no-store" {
		t.Fatalf("expected Cache-Control: no-store, got %q", got)
	}

	var created irohCodeEntry
	if err := json.Unmarshal(regRec.Body.Bytes(), &created); err != nil {
		t.Fatalf("failed to decode created entry: %v", err)
	}
	if !isValidIrohCode(created.Code) {
		t.Fatalf("generated code %q is invalid", created.Code)
	}
	wantExpires := now.Load() + irohCodeTTL.Milliseconds()
	if created.ExpiresAtMs != wantExpires {
		t.Fatalf("expected expiresAtMs %d, got %d", wantExpires, created.ExpiresAtMs)
	}

	// Case-insensitive lookup.
	getRec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/"+strings.ToLower(created.Code), "198.51.100.2:2000", nil)
	if getRec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", getRec.Code, getRec.Body.String())
	}
	var resolved irohCodeEntry
	if err := json.Unmarshal(getRec.Body.Bytes(), &resolved); err != nil {
		t.Fatalf("failed to decode resolved entry: %v", err)
	}
	if resolved != created {
		t.Fatalf("resolved entry %+v != created entry %+v", resolved, created)
	}

	// Registration without relayUrl omits relayUrl from JSON.
	noRelayRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.1:1001", map[string]string{
		"nodeId": "node-beta-456",
		"token":  "tok-secret-2",
	})
	if noRelayRec.Code != http.StatusCreated {
		t.Fatalf("expected 201 without relayUrl, got %d: %s", noRelayRec.Code, noRelayRec.Body.String())
	}
	var rawNoRelay map[string]interface{}
	if err := json.Unmarshal(noRelayRec.Body.Bytes(), &rawNoRelay); err != nil {
		t.Fatalf("failed to decode raw response: %v", err)
	}
	if _, exists := rawNoRelay["relayUrl"]; exists {
		t.Fatalf("expected relayUrl to be omitted when empty, got %v", rawNoRelay["relayUrl"])
	}

	// Explicit code containing L (valid in 34-char alphabet) normalizes to uppercase.
	customRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.1:1002", map[string]string{
		"nodeId": "node-gamma-789",
		"token":  "tok-secret-3",
		"code":   "ab12l9",
	})
	if customRec.Code != http.StatusCreated {
		t.Fatalf("expected 201 for explicit code, got %d: %s", customRec.Code, customRec.Body.String())
	}
	var custom irohCodeEntry
	if err := json.Unmarshal(customRec.Body.Bytes(), &custom); err != nil {
		t.Fatalf("failed to decode custom entry: %v", err)
	}
	if custom.Code != "AB12L9" {
		t.Fatalf("expected normalized code AB12L9, got %q", custom.Code)
	}
	customGet := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/ab12l9", "198.51.100.3:3000", nil)
	if customGet.Code != http.StatusOK {
		t.Fatalf("expected 200 for custom lookup, got %d", customGet.Code)
	}

	// Missing and malformed lookup codes.
	missingRec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/ZZZZZZ", "198.51.100.3:3001", nil)
	if missingRec.Code != http.StatusNotFound || decodeErrorCode(t, missingRec) != "no_such_code" {
		t.Fatalf("expected 404 no_such_code, got %d: %s", missingRec.Code, missingRec.Body.String())
	}
	for _, bad := range []string{"ABC", "ABCDEFG", "ABCDEO", "ABCDEI"} {
		rec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/"+bad, "198.51.100.3:3002", nil)
		if rec.Code != http.StatusUnprocessableEntity || decodeErrorCode(t, rec) != "invalid_code" {
			t.Fatalf("expected 422 invalid_code for %q, got %d: %s", bad, rec.Code, rec.Body.String())
		}
	}
}

func TestIrohCodesGeneratedUniquenessAndAlphabet(t *testing.T) {
	store := newIrohCodeStore(irohCodeTTL, irohCodeMaxEntries, func() int64 { return 1_000_000 })
	seen := make(map[string]struct{}, 200)
	for i := 0; i < 200; i++ {
		entry, err := store.register("node-1", "", "tok-1", "")
		if err != nil {
			t.Fatalf("register %d failed: %v", i, err)
		}
		if len(entry.Code) != irohCodeLength {
			t.Fatalf("code %q length = %d, want %d", entry.Code, len(entry.Code), irohCodeLength)
		}
		if strings.ContainsAny(entry.Code, "OI") {
			t.Fatalf("code %q contains disallowed O or I", entry.Code)
		}
		for j := 0; j < len(entry.Code); j++ {
			if strings.IndexByte(irohCodeAlphabet, entry.Code[j]) < 0 {
				t.Fatalf("code %q contains invalid char %q", entry.Code, entry.Code[j])
			}
		}
		if _, dup := seen[entry.Code]; dup {
			t.Fatalf("duplicate code generated: %q", entry.Code)
		}
		seen[entry.Code] = struct{}{}
	}
}

func TestIrohCodesValidationRejectsInvalidFields(t *testing.T) {
	now := func() int64 { return 1_000_000 }
	mux := setupIrohTestMux(t, irohCodeTTL, irohCodeMaxEntries, now)

	cases := []struct {
		name    string
		payload map[string]string
		wantErr string
	}{
		{
			name:    "empty nodeId",
			payload: map[string]string{"nodeId": "   ", "token": "tok"},
			wantErr: "invalid_node_id",
		},
		{
			name:    "nodeId too long",
			payload: map[string]string{"nodeId": strings.Repeat("a", 129), "token": "tok"},
			wantErr: "invalid_node_id",
		},
		{
			name:    "empty token",
			payload: map[string]string{"nodeId": "node-1", "token": ""},
			wantErr: "invalid_token",
		},
		{
			name:    "token too long",
			payload: map[string]string{"nodeId": "node-1", "token": strings.Repeat("t", 129)},
			wantErr: "invalid_token",
		},
		{
			name:    "relayUrl ftp scheme",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "ftp://relay.example"},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "relayUrl missing host",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "https://"},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "relayUrl port only",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "http://:8080"},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "relayUrl embedded userinfo",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "https://user:pass@relay.example"},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "relayUrl with space",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "https://relay.example/a b"},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "relayUrl too long",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "relayUrl": "https://relay.example/" + strings.Repeat("x", 240)},
			wantErr: "invalid_relay_url",
		},
		{
			name:    "code wrong length",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "code": "ABCDE"},
			wantErr: "invalid_code",
		},
		{
			name:    "code contains O",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "code": "ABCDEO"},
			wantErr: "invalid_code",
		},
		{
			name:    "code contains I",
			payload: map[string]string{"nodeId": "node-1", "token": "tok", "code": "ABCDEI"},
			wantErr: "invalid_code",
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			rec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.10:1234", tc.payload)
			if rec.Code != http.StatusUnprocessableEntity {
				t.Fatalf("expected 422, got %d: %s", rec.Code, rec.Body.String())
			}
			if got := decodeErrorCode(t, rec); got != tc.wantErr {
				t.Fatalf("expected error %q, got %q", tc.wantErr, got)
			}
		})
	}

	// Valid http:// relayUrl is accepted.
	httpRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.11:1234", map[string]string{
		"nodeId":   "node-http",
		"token":    "tok-http",
		"relayUrl": "http://192.0.2.5:3340",
	})
	if httpRec.Code != http.StatusCreated {
		t.Fatalf("expected 201 for http:// relayUrl, got %d: %s", httpRec.Code, httpRec.Body.String())
	}

	// Malformed JSON is rejected.
	badReq := httptest.NewRequest(http.MethodPost, "/api/iroh-codes", strings.NewReader("{bad"))
	badReq.RemoteAddr = "198.51.100.12:1234"
	badRec := httptest.NewRecorder()
	mux.ServeHTTP(badRec, badReq)
	if badRec.Code != http.StatusUnprocessableEntity || decodeErrorCode(t, badRec) != "invalid_json" {
		t.Fatalf("expected 422 invalid_json, got %d: %s", badRec.Code, badRec.Body.String())
	}
}

func TestIrohCodesCollisionAndCapacityHandling(t *testing.T) {
	var now atomic.Int64
	now.Store(5_000_000)
	mux := setupIrohTestMux(t, irohCodeTTL, 2, now.Load)

	rec1 := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.20:1000", map[string]string{
		"nodeId": "node-1",
		"token":  "tok-1",
		"code":   "ABCDEF",
	})
	if rec1.Code != http.StatusCreated {
		t.Fatalf("expected 201, got %d: %s", rec1.Code, rec1.Body.String())
	}

	// Different nodeId requesting the same live code gets 409 code_in_use.
	conflictRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.20:1001", map[string]string{
		"nodeId": "node-2",
		"token":  "tok-2",
		"code":   "abcdef",
	})
	if conflictRec.Code != http.StatusConflict || decodeErrorCode(t, conflictRec) != "code_in_use" {
		t.Fatalf("expected 409 code_in_use, got %d: %s", conflictRec.Code, conflictRec.Body.String())
	}

	// Second distinct entry fills maxEntries=2.
	rec2 := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.20:1002", map[string]string{
		"nodeId": "node-2",
		"token":  "tok-2",
		"code":   "GHJKLM",
	})
	if rec2.Code != http.StatusCreated {
		t.Fatalf("expected 201, got %d: %s", rec2.Code, rec2.Body.String())
	}

	// Third distinct entry is rejected with 503 store_full.
	fullRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.20:1003", map[string]string{
		"nodeId": "node-3",
		"token":  "tok-3",
	})
	if fullRec.Code != http.StatusServiceUnavailable || decodeErrorCode(t, fullRec) != "store_full" {
		t.Fatalf("expected 503 store_full, got %d: %s", fullRec.Code, fullRec.Body.String())
	}

	// Same nodeId refreshing its own existing code succeeds even at capacity.
	now.Add(10_000)
	refreshRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.20:1004", map[string]string{
		"nodeId":   "node-1",
		"token":    "tok-1-new",
		"relayUrl": "https://relay2.example.com",
		"code":     "ABCDEF",
	})
	if refreshRec.Code != http.StatusCreated {
		t.Fatalf("expected 201 for refresh, got %d: %s", refreshRec.Code, refreshRec.Body.String())
	}
	var refreshed irohCodeEntry
	if err := json.Unmarshal(refreshRec.Body.Bytes(), &refreshed); err != nil {
		t.Fatalf("failed to decode refreshed entry: %v", err)
	}
	if refreshed.Token != "tok-1-new" || refreshed.RelayURL != "https://relay2.example.com" {
		t.Fatalf("unexpected refreshed entry: %+v", refreshed)
	}
	if refreshed.ExpiresAtMs != now.Load()+irohCodeTTL.Milliseconds() {
		t.Fatalf("expected refreshed expiresAtMs %d, got %d", now.Load()+irohCodeTTL.Milliseconds(), refreshed.ExpiresAtMs)
	}
}

func TestIrohCodesTTLExpiration(t *testing.T) {
	var now atomic.Int64
	now.Store(10_000_000)
	mux := setupIrohTestMux(t, irohCodeTTL, 1, now.Load)

	regRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.30:1000", map[string]string{
		"nodeId": "node-1",
		"token":  "tok-1",
		"code":   "NPQRST",
	})
	if regRec.Code != http.StatusCreated {
		t.Fatalf("expected 201, got %d: %s", regRec.Code, regRec.Body.String())
	}
	var created irohCodeEntry
	if err := json.Unmarshal(regRec.Body.Bytes(), &created); err != nil {
		t.Fatalf("failed to decode created entry: %v", err)
	}

	// Just before expiration, entry is still live.
	now.Store(created.ExpiresAtMs - 1)
	liveRec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/NPQRST", "198.51.100.30:1001", nil)
	if liveRec.Code != http.StatusOK {
		t.Fatalf("expected 200 before expiry, got %d", liveRec.Code)
	}

	// At expiration timestamp, entry is expired and evicted lazily on read.
	now.Store(created.ExpiresAtMs)
	expRec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/NPQRST", "198.51.100.30:1002", nil)
	if expRec.Code != http.StatusNotFound || decodeErrorCode(t, expRec) != "no_such_code" {
		t.Fatalf("expected 404 no_such_code at expiry, got %d: %s", expRec.Code, expRec.Body.String())
	}

	// A different node can now claim the expired code even with maxEntries=1.
	reuseRec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "198.51.100.31:1000", map[string]string{
		"nodeId": "node-2",
		"token":  "tok-2",
		"code":   "NPQRST",
	})
	if reuseRec.Code != http.StatusCreated {
		t.Fatalf("expected 201 reusing expired code, got %d: %s", reuseRec.Code, reuseRec.Body.String())
	}
}

func TestIrohCodesRateLimiting(t *testing.T) {
	now := func() int64 { return 20_000_000 }
	mux := setupIrohTestMux(t, irohCodeTTL, irohCodeMaxEntries, now)

	// Registration limit: 20/min per IP.
	for i := 0; i < irohRegisterRatePerMinute; i++ {
		rec := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "203.0.113.10:1234", map[string]string{
			"nodeId": "node-rl",
			"token":  "tok-rl",
		})
		if rec.Code != http.StatusCreated {
			t.Fatalf("register %d expected 201, got %d: %s", i+1, rec.Code, rec.Body.String())
		}
	}
	overReg := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "203.0.113.10:1234", map[string]string{
		"nodeId": "node-rl",
		"token":  "tok-rl",
	})
	if overReg.Code != http.StatusTooManyRequests || decodeErrorCode(t, overReg) != "rate_limited" {
		t.Fatalf("expected 429 rate_limited on register, got %d: %s", overReg.Code, overReg.Body.String())
	}
	otherReg := doJSONRequest(mux, http.MethodPost, "/api/iroh-codes", "203.0.113.11:1234", map[string]string{
		"nodeId": "node-rl-other",
		"token":  "tok-rl-other",
	})
	if otherReg.Code != http.StatusCreated {
		t.Fatalf("expected 201 from distinct IP, got %d: %s", otherReg.Code, otherReg.Body.String())
	}

	// Lookup limit: 60/min per IP.
	for i := 0; i < irohLookupRatePerMinute; i++ {
		rec := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/ZZZZZZ", "203.0.113.20:1234", nil)
		if rec.Code != http.StatusNotFound {
			t.Fatalf("lookup %d expected 404, got %d: %s", i+1, rec.Code, rec.Body.String())
		}
	}
	overLookup := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/ZZZZZZ", "203.0.113.20:1234", nil)
	if overLookup.Code != http.StatusTooManyRequests || decodeErrorCode(t, overLookup) != "rate_limited" {
		t.Fatalf("expected 429 rate_limited on lookup, got %d: %s", overLookup.Code, overLookup.Body.String())
	}
	otherLookup := doJSONRequest(mux, http.MethodGet, "/api/iroh-codes/ZZZZZZ", "203.0.113.21:1234", nil)
	if otherLookup.Code != http.StatusNotFound {
		t.Fatalf("expected 404 from distinct IP, got %d: %s", otherLookup.Code, otherLookup.Body.String())
	}
}
