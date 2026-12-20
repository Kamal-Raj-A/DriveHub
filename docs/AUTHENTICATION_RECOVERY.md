# Account verification and recovery

## Mailpit and Gmail SMTP

The default MAIL_MODE is MAILPIT. Start `docker compose up -d --wait mysql redis mailpit` before running the development API. Open [Mailpit](http://127.0.0.1:8025/) for synthetic messages. Keep it private. Anyone with inbox access can read active recovery secrets. Use MAIL_HOST=127.0.0.1 and MAIL_PORT=1025 from the host, or MAIL_HOST=mailpit on the container network. This transport accepts only local endpoints and never uses SMTP credentials.

### Private Gmail setup

1. Use an account you control. Turn on [Google 2-Step Verification](https://support.google.com/accounts/answer/185833?hl=en). Create an [App Password](https://myaccount.google.com/apppasswords) for DriveHub if permitted by your account policy. Never use the normal Google password.
2. Store settings in a private backend environment file outside tracked files. For a host-run backend the ignored root .env is already imported. For Compose pass a restricted backend environment file to the approved deployment command. The isolated desktop review uses its own ignored override. The approved multi-user override clears the recipient restriction only in the running review backend. The private file retains the original single-inbox setting for rollback. Keep mail values out of Vite, screenshots, terminal history and shared logs.
3. Use the following [Gmail submission settings](https://developers.google.com/workspace/gmail/imap/imap-smtp). Enter the full Gmail address as MAIL_USERNAME and MAIL_FROM. Enter the App Password without display spaces in MAIL_PASSWORD. Set MAIL_ALLOWED_RECIPIENT to one inbox you control for private testing. An empty allowlist setting permits ordinary transactional mail to all recipients, so review this explicitly before hosting.

```dotenv
MAIL_MODE=SMTP
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_USERNAME=
MAIL_PASSWORD=
MAIL_FROM=
MAIL_FROM_NAME=DriveHub
MAIL_ALLOWED_RECIPIENT=
MAIL_SMTP_AUTH=true
MAIL_STARTTLS_ENABLE=true
MAIL_STARTTLS_REQUIRED=true
```

4. Restart the host API or recreate just the backend container with its updated environment. A container restart alone retains old variables. Never print expanded Compose configuration. Keep FRONTEND_URL set to the exact browser origin for recovery links.
5. Register a fresh address matching the allowed recipient. Check the backend for the fixed acceptance event for verification, check the inbox and spam folder, then enter the code on the verification page. Confirm receipt separately. SMTP acceptance alone does not establish delivery. If authentication fails, check account eligibility and the App Password. If the connection fails, check outbound port 587, DNS and the trust chain. Never disable certificate checks. After correcting settings request a new code when the countdown expires. Revoke unused App Passwords.

The [Spring mail integration](https://docs.spring.io/spring-boot/reference/io/email.html) uses JavaMailSender with a five-second connect timeout and ten-second read and write timeouts. SMTP requires authentication, STARTTLS and server identity checks against JVM trust roots. No trust-all option or fallback is configured. Other authenticated STARTTLS submission providers can supply their own host, port and approved sender. Legacy SMTP_HOST, SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD, SMTP_AUTH and SMTP_TLS remain fallback setting names. Explicitly select SMTP for remote delivery.

### Transactional messages

Both alternatives in each UTF-8 message carry the same action. Emails are dispatched asynchronously only after commit. The booking transition and applied Test Mode payment share one confirmation. The unique booking/status notice, locked payment transition, scoped quotation revision and single vendor decision guard against duplicate effects. Only actual cancellations trigger cancellation mail. Registration and recovery use separate challenge purposes and do not send passwords.

Provider failures leave account, booking, payment and inbox state intact. Sanitized logs record acceptance, authentication failure or a general failure. The client reports a request, never an assurance of delivery. Resend requests can replace undelivered codes after the cooldown. There is no durable mail spool or automatic retry of ambiguous submissions. The test profile ignores remote SMTP credentials and uses isolated loopback transport or test doubles.

## Registration and sign-in

1. Register a customer or business. Open the latest verification email, type or paste its six digits on **Verify email**, then sign in. Newly bootstrapped development administrators use **Verify email** on the login page and can request a resend.
2. New accounts are PENDING until verification. An ordinary login needs no second code. Verification leaves the vendor decision and existing roles untouched. Admin privileges still require authorized initialization.
3. V7 classifies pre-existing accounts as LEGACY. They retain their previous access so operators and customers can sign in. They have no proof-of-verification timestamp. Review legacy addresses before any public use and use a fresh cloud database.
4. The change-email link on the verification screen changes the lookup address only. Account email edits have no public API. Any future address replacement must lock the user, check uniqueness, clear challenges and verified_at, increment security_version, set PENDING and issue a fresh address-bound code before granting access.

A valid new or duplicate signup receives the same acknowledgement. If you already have an account, sign in or request recovery. A pending account can request another code. Registration retries never replace a password. See [delivery limits](SECURITY.md#outbound-mail-limits).

One challenge per account and purpose is valid. The six-digit SecureRandom value is bound to user ID, normalized address and purpose using HMAC-SHA256 with a domain prefix. Each resend after 60 seconds replaces it. Five failed attempts exhaust the code. Default lifetime is ten minutes. Failed attempts commit even when the HTTP request is rejected. MySQL row locks serialize competing attempts. A successful verification clears outstanding challenges.

## Passwords and recovery

Use **Security** to change a known password. Supply the current one, then enter a different passphrase twice. New passwords require 15 or more Unicode characters within 72 UTF-8 bytes. Spaces are welcome. Avoid NUL. The strength meter is advisory. BCrypt cost is 12. The limit prevents byte truncation. See [OWASP authentication guidance](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html).

**Forgot password?** returns the same acknowledgement for eligible and unknown addresses. Open the newest email in a trusted browser. A 32-byte random secret travels in the URL fragment. The client removes the fragment on mount and submits the secret in a POST body. Refreshing the page loses the secret. Use the original email or request a replacement. Only its keyed digest is stored. The challenge is bound to the current address, expires after 15 minutes by default and is consumed under lock. A replacement invalidates the previous link. See [OWASP recovery guidance](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html).

Both operations advance the account security version, invalidating previously issued JWTs on subsequent protected requests. The client discards private cached data and requires a fresh login. Recovery cannot approve, enable or promote an account. Email verification, reset and change generate in-app notices and after-commit mail. SMTP errors leave committed account changes intact. Delivery is best effort without a durable retry queue. Check the inbox and request a new challenge after an outage.

Configure OTP_MINUTES, RESET_MINUTES and FRONTEND_URL on the backend. Use a trusted origin without a trailing slash, path or query. Only loopback permits plain HTTP. Keep SMTP secrets outside Git and Vite. See [hosted prerequisites](CLOUD_DEPLOYMENT.md#email-and-test-checkout).
