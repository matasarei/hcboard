# Privacy Policy for hcboard

**Effective Date:** December 16, 2026  
**Repository:** [github.com/matasarei/hcboard](https://github.com/matasarei/hcboard)  
**Licence:** Apache-2.0  

hcboard is an open-source on-screen keyboard (Input Method Editor) for Android designed with a strict, verifiable commitment to user privacy: **it does not collect, store, transmit, or monetize any user data.**

---

## 1. No Network Access (The Technical Guarantee)

hcboard does **not** request the `android.permission.INTERNET` permission in its Android Manifest. 

Because the permission is absent, the Android operating system sandbox strictly prevents the application from establishing network connections, sending HTTP requests, or transmitting data over Wi-Fi or cellular networks. Even if code attempted to send data, Android would block it at the system kernel level.

There are no remote servers, no analytics, no crash reporting SDKs, no ad frameworks, and no tracking libraries of any kind.

---

## 2. Keystrokes & Input Data

* **Zero Keystroke Logging:** Nothing you type is ever recorded, logged, or saved to storage automatically. The only text the app stores on your device is what you explicitly add or block in Custom words and the Macros you create.
* **No Cloud Processing:** All keyboard operations (typing, modifier chording, glide typing, suggestion generation) occur 100% locally on your device.
* **Transient Memory:** Text input is processed in real-time and handed directly to the active application via Android's standard `InputConnection` interface.

---

## 3. Word Suggestions & Dictionaries

* **Local Bundled Dictionaries:** All vocabulary and language word lists ship directly inside the app package (`assets/dictionaries/`). No dictionaries or language models are ever downloaded from the internet.
* **Candidate Calculation:** Autocorrect and completion suggestions inspect only the word immediately preceding the text cursor.
* **Custom Words:** Words you explicitly add or block in Settings → Suggestions → Custom words are stored locally per language in Android Jetpack DataStore.
* **Sensitive Field Opt-Out:** In compliance with Android IME guidelines, suggestions and autocorrect are automatically and completely disabled in password fields, PIN/number fields, e-mail fields, URI fields, and terminal emulators. An app that asks for no suggestions gets none unless you explicitly allow that app with "Suggest in this app" in the gear sheet; that override never applies to password, PIN/number, e-mail, URI, or terminal fields.

---

## 4. Passwords & Autofill Security

* **Inline Suggestions:** Autofill suggestion chips shown in the toolbar are rendered directly by your device's chosen Password Manager via AndroidX Autofill. hcboard merely hosts the container view and cannot read or inspect the credentials inside those views.
* **"Fill a Login" Screen (`FillActivity`):** When filling credentials into terminal emulators or apps that do not support inline suggestions:
  * The screen is locked with `WindowManager.LayoutParams.FLAG_SECURE` to prevent screenshots, screen recording, and exposure in recent-app previews.
  * The username and password provided by your password manager are stored only in transient memory for a maximum of 30 seconds for a single, one-time injection into the requesting application. Started from a username field, the username is typed there and the password into the next password field of the same application, within 10 seconds; started from a password field or a terminal, only the password is typed. Switching to another application discards them.
  * Once committed, the memory reference is immediately wiped. Credentials are never written to disk, never logged, and never included in Android Intents or Bundles.

---

## 5. Local Data, Macros, Backups & Diagnostics

* **Local Preferences & Custom Words:** User preferences (such as keyboard height, selected theme, haptic feedback, and enabled languages) and custom words are stored on your device using Android Jetpack DataStore.
* **Macros & Secret Texts:** Macros are saved locally in their own DataStore. Text blocks marked **Secret** are masked on screen and encrypted at rest using AES-GCM with a key kept in the Android Keystore that never leaves the device. A **Copy field** block puts the active field's text on the clipboard only when you run the macro, does nothing in password fields, and marks the clipboard entry sensitive when the macro also includes a secret or random keys.
* **Android Auto Backup:** Your preferences, custom words, and macros (`datastore/`) are included in Android's own cloud backup and device transfer when you have Android backup turned on. Secret macro texts carry only their Keystore-encrypted form and cannot be decrypted on another device.
* **Manual Backup Export & Import:** Exporting writes a JSON file only where you save it through Android's system file picker; hcboard still has no network access. Secret macro texts in the export are encrypted with a passphrase you choose (PBKDF2-SHA256 and AES-GCM) that is never stored anywhere.
* **Diagnostics:** The diagnostics section in Settings is hidden until you tap "Show diagnostics". It displays only the app version and the commit it was built from, window insets, input types, target package names, and the keyboard window's last moves held in transient memory to help diagnose layout issues. "Copy diagnostics" puts that same text on the clipboard, only when you tap it. It never displays or records typed content.

---

## 6. Children's Privacy

hcboard does not collect, store, or transmit personal information from anyone, including children under the age of 13.

---

## 7. Open Source Verification

Because privacy claims should be independently verifiable, hcboard is fully open source under the Apache License 2.0. The complete source code, build scripts, and resource definitions are publicly available at:

[https://github.com/matasarei/hcboard](https://github.com/matasarei/hcboard)

---

## 8. Contact

If you have any questions or feedback regarding this Privacy Policy or hcboard's security architecture, you may open an issue on GitHub:

* **GitHub Issues:** [https://github.com/matasarei/hcboard/issues](https://github.com/matasarei/hcboard/issues)
