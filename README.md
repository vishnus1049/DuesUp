# DuesUp

Track money you lend and borrow with friends. Both people see the same balance, synced live.

- **You gave / You got** entries (Khatabook style), **Split a bill**, **Settle up**
- Add a friend by email; when they sign in with that email they join the same ledger
- Works offline; entries sync when you're back online (a clock icon marks unsynced ones)
- Reminders and invites shared through WhatsApp or any app
- Sign in with Google or email; account deletion in Settings

Stack: Kotlin + Jetpack Compose, Firebase Auth + Cloud Firestore. minSdk 26, targetSdk 36. Package `app.duesup`.

## Build

Every push to `main` runs GitHub Actions: unit tests, then a debug APK (artifact `duesup-debug-apk`).
The build summary shows whether Firebase is configured and the debug key's SHA-1/SHA-256.

## Firebase setup (one time)

1. Create a Firebase project. Add an **Android app** with package name `app.duesup`.
2. Add the debug SHA-1 and SHA-256 shown in the build summary (needed for Google sign-in).
3. **Authentication → Sign-in method:** enable **Email/Password** and **Google**.
4. **Firestore Database → Create database** (production mode, region `asia-south1` Mumbai).
5. **Firestore → Rules:** paste the contents of [`firestore.rules`](firestore.rules) and publish.
6. Download `google-services.json` again (after adding SHA keys) and save its full contents as the
   repo secret **`GOOGLE_SERVICES_JSON`** (Settings → Secrets and variables → Actions).
7. Re-run the workflow. Install the APK from the run's artifacts.

## Data model

```
ledgers/{id}
  a, b            uid of creator / friend (b is null until the friend joins)
  members         [a, b]  — used for access and queries
  aName, bName    display names
  bEmail          friend's email (lowercase); a verified user with this email can join
  net             what b owes a, in paise (kept in sync with FieldValue.increment)
  entries/{id}
    giver         "a" | "b" — who handed over the money
    amount        paise
    kind          money | split | settle
    total         full bill for splits
    note, date, createdBy
```

## Release (Play Store)

Add `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` secrets to get a signed AAB.
Add the release key's SHA-1 (and Play App Signing SHA-1 later) to Firebase too.
Play needs: privacy policy URL, account-deletion web page/form, Data Safety (name, email, financial
info; encrypted in transit; users can request deletion), and a 12-tester closed test for 14 days.
