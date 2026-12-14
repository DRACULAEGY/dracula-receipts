# Attribution and changes

This app is a rebranded build of **Incoming SMS to URL forwarder** by Konstantin
Bogomolov:

    https://github.com/bogkonstantin/android_income_sms_gateway_webhook

Used under the MIT License, Copyright (c) 2021 Konstantin Bogomolov. The full
license text is in `LICENSE.txt` and is shipped with every release.

Changes made for this build:

- app name `إيصالات دراكولا`, applicationId `com.dracula.receipts`, own launcher icon
- one forwarding rule is created on first launch (endpoint, `{"text":"%text%"}` body,
  any sender), so nothing has to be typed on the phone
- every delivery attempt is written to a small on-device log (`DeliveryLog.java`)
  and shown in the app's log screen

Everything else, including SMS receiving, the manifest SMS receiver, retries,
the foreground service and the restart after reboot, is upstream code.
