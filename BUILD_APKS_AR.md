# إنشاء ملفات APK — أمان العائلة

## البناء الآلي
كل تحديث إلى الفرع `main` يشغّل GitHub Actions workflow باسم **Build Android APKs**.

بعد انتهاء التشغيل بنجاح:
1. افتح تبويب Actions في المستودع.
2. افتح أحدث تشغيل ناجح.
3. نزّل Artifact باسم `family-guardian-debug-apks`.
4. ستجد APK ولي الأمر وAPK الطفل داخله.

## عنوان الخادم
الإصدار الحالي يبنى افتراضيًا بعنوان غير تشغيلي `https://example.invalid` حتى لا يتصل التطبيق بخادم غير موثوق. بعد نشر API على نطاق HTTPS، أضف Repository Variable باسم `API_BASE_URL` من Settings → Secrets and variables → Actions → Variables ثم أعد تشغيل البناء.

## تنبيه
هذه ملفات Debug للاختبار وليست نسخة Release موقعة للنشر على Google Play. لا تعتبر البناء الناجح إثباتًا لاكتمال الرقابة أو صحة التكامل؛ اختبر الحساب والربط على جهازين مع خادم فعلي.