# Attribution and changes

This app is a rebranded, Arabic-localised build of **Incoming SMS to URL
forwarder** by Konstantin Bogomolov:

    https://github.com/bogkonstantin/android_income_sms_gateway_webhook

Used under the MIT License, Copyright (c) 2021 Konstantin Bogomolov. The full
license text is in `LICENSE.txt` and is shipped with every release.

Changes made for this build:

- app name `إيصالات دراكولا`, applicationId `com.dracula.receipts`, own launcher icon,
  version 1.1.0 (versionCode 14)
- every user-visible string is Arabic and lives in the default `res/values/strings.xml`,
  so the app reads in Arabic on any phone language; `ArabicLocale` pins the app locale
  to `ar-EG` so layouts are laid out right-to-left
- the SIM-slot spinner labels and the empty log line were hardcoded English in
  upstream code and are now Arabic string resources
- letter spacing removed from the section-header style, which breaks Arabic's
  joined letterforms
- one forwarding rule is created on first launch (endpoint, `{"text":"%text%"}` body,
  any sender), so nothing has to be typed on the phone
- every delivery attempt is written to a small on-device log (`DeliveryLog.java`)
  and shown in the app's log screen

Everything else, including SMS receiving, the manifest SMS receiver, retries,
the foreground service and the restart after reboot, is upstream code.
