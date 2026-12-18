# Account verification and recovery

## Local email

Start `docker compose up -d --wait mysql redis mailpit` before the development API. Spring Boot Mail connects to 127.0.0.1 port 1025 without credentials. Open [Mailpit](http://127.0.0.1:8025/) to read synthetic mail, including addresses ending in example.invalid. For a containerized API on the same network use SMTP_HOST=mailpit. Keep the inbox private. Anyone with access can read active recovery links. Never forward mail, share the inbox or capture codes in screenshots.

## Registration and sign-in

1. Register a customer or business. Open the latest verification email, type or paste its six digits on **Verify email**, then sign in. Newly bootstrapped development administrators use **Verify email** on the login page and can request a resend.
2. New accounts are PENDING until verification. An ordinary login needs no second code. Verification leaves the vendor decision and existing roles untouched. Admin privileges still require authorized initialization.
3. V7 classifies pre-existing accounts as LEGACY. They retain their previous access so operators and customers can sign in. They have no proof-of-verification timestamp. Review legacy addresses before any public use and use a fresh cloud database.
4. The change-email link on the verification screen changes the lookup address only. Account email edits have no public API. Any future address replacement must lock the user, check uniqueness, clear challenges and verified_at, increment security_version, set PENDING and issue a fresh address-bound code before granting access.

One challenge per account and purpose is valid. The six-digit SecureRandom value is bound to user ID, normalized address and purpose using HMAC-SHA256 with a domain prefix. Each resend after 60 seconds replaces it. Five failed attempts exhaust the code. Default lifetime is ten minutes. Failed attempts commit even when the HTTP request is rejected. MySQL row locks serialize competing attempts. A successful verification clears outstanding challenges.

## Passwords and recovery

Use **Security** to change a known password. Supply the current one, then enter a different passphrase twice. New passwords require 15 or more Unicode characters within 72 UTF-8 bytes. Spaces are welcome. Avoid NUL. The strength meter is advisory. BCrypt cost is 12. The limit prevents byte truncation. See [OWASP authentication guidance](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html).

**Forgot password?** returns the same acknowledgement for eligible and unknown addresses. Open the newest email in a trusted browser. A 32-byte random secret travels in the URL fragment. The client removes the fragment on mount and submits the secret in a POST body. Refreshing the page loses the secret. Use the original email or request a replacement. Only its keyed digest is stored. The challenge is bound to the current address, expires after 15 minutes by default and is consumed under lock. A replacement invalidates the previous link. See [OWASP recovery guidance](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html).

Both operations advance the account security version, invalidating previously issued JWTs on subsequent protected requests. The client discards private cached data and requires a fresh login. Recovery cannot approve, enable or promote an account. Email verification, reset and change generate in-app notices and after-commit mail. SMTP errors leave committed account changes intact. Delivery is best effort without a durable retry queue. Check the inbox and request a new challenge after an outage.

Configure OTP_MINUTES, RESET_MINUTES and FRONTEND_URL on the backend. Use a trusted origin without a trailing slash, path or query. Only loopback permits plain HTTP. Keep SMTP secrets outside Git and Vite. See [hosted prerequisites](CLOUD_DEPLOYMENT.md#email-and-test-checkout).
