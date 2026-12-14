# إيصالات دراكولا

تطبيق أندرويد بيقرا رسايل SMS الواردة ويبعتها على إندبوينت الإيصالات عندنا.

```
POST https://dracula-provider.drakwlaalhakmalazm.workers.dev/api/receipt
{"text": "<نص الرسالة زي ما هو>"}
```

## التحميل

من صفحة [Releases](../../releases): نزّل أحدث `dracula-receipts.apk`.

## التركيب

1. نزّل الـAPK وافتحه.
2. لو ظهر تحذير Play Protect: **More details** ← **Install anyway**.
3. افتح التطبيق واسمح له بالرسايل (Allow).

مش محتاج تكتب أي حاجة: الرابط والقاعدة والجسم `{"text":"%text%"}` كلهم متعبّين جوه التطبيق.

## إزاي بيشتغل

- بيبعت كل رسالة SMS واردة، والسيرفر هو اللي يقرر يقبلها (200) أو يرفضها (400).
- بيشتغل كـ foreground service، وبيرجع يشتغل لوحده بعد إعادة تشغيل الموبايل.
- سجل محلي جوه التطبيق: من ⋮ ← **السجل**، آخر ٢٠٠ محاولة إرسال.
- لو الإرسال فشل بيرجع يحاول تاني، والرسايل اللي بتفشل نهائيًا بتتحفظ وتنفع تتبعت تاني.

## الواجهة

الواجهة كلها عربي واتجاهها من اليمين للشمال، مهما كانت لغة الموبايل. التطبيق مش بيتبعت على Google Play (جوجل مش بتسمح بصلاحية قراءة الرسايل للاستخدام ده).

## البناء

من تاب **Actions** ← **Build APK** ← **Run workflow**. أو أي push على `main`. الـAPK بينزل في Releases.

## المصدر والرخصة

مبني على [android_income_sms_gateway_webhook](https://github.com/bogkonstantin/android_income_sms_gateway_webhook) لـ Konstantin Bogomolov، رخصة MIT — الرخصة كاملة في `LICENSE.txt`، والتعديلات في `NOTICE.md`.
