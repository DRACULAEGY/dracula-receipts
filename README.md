# إيصالات دراكولا

تطبيق أندرويد بيقرا رسايل SMS الواردة ويبعتها على إندبوينت الإيصالات عندنا.

```
POST https://dracula-provider.drakwlaalhakmalazm.workers.dev/api/receipt
{"text": "<نص الرسالة زي ما هو>"}
```

## التحميل

من صفحة [Releases](../../releases): نزّل `dracula-receipts.apk`.

## التركيب

1. نزّل الـAPK وافتحه.
2. لو ظهر تحذير Play Protect: **More details** ← **Install anyway**.
3. افتح التطبيق واسمح له بالرسايل (Allow).

مش محتاج تكتب أي حاجة: الرابط والقاعدة والجسم `{"text":"%text%"}` كلهم متعبّين جوه التطبيق.

## إزاي بيشتغل

- بيبعت كل رسالة SMS واردة، والسيرفر هو اللي يقرر يقبلها (200) أو يرفضها (400).
- بيشتغل كـ foreground service، وبيرجع يشتغل لوحده بعد إعادة تشغيل الموبايل.
- سجل محلي جوه التطبيق: من ⋮ ← **Syslog**، آخر ٢٠٠ محاولة إرسال.
- لو الإرسال فشل بيرجع يحاول تاني، والرسايل اللي بتفشل نهائيًا بتتحفظ وتنفع تتبعت تاني من ⋮ ← Retry.

## البناء

من تاب **Actions** ← **Build APK** ← **Run workflow**. أو أي push على `main`. الـAPK بينزل في Releases.

## المصدر والرخصة

مبني على [android_income_sms_gateway_webhook](https://github.com/bogkonstantin/android_income_sms_gateway_webhook) لـ Konstantin Bogomolov، رخصة MIT — الرخصة كاملة في `LICENSE.txt`، والتعديلات في `NOTICE.md`.
