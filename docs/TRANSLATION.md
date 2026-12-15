# Translation decision · الترجمة غير مفعّلة

The [Android integration guide](https://developers.google.com/ml-kit/language/translation/android) lists com.google.mlkit:translate:17.0.3 and API 23+. NATIQ still declares minSdk 21. [Arabic and English](https://developers.google.com/ml-kit/language/translation/translation-language-support) are available. After downloading language models (roughly 30 MB per language) translation can run offline. Models would require user-approved downloads, explicit removal and lifecycle controls. This is distinct from online translation quality.

[Usage restrictions](https://developers.google.com/ml-kit/language/translation/translation-terms) require Google Cloud Translation attribution and branding, and restrict integration on embedded devices without written permission. [Terms](https://developers.google.com/ml-kit/terms) describe on-device text processing and outbound utilization and performance metrics. [Android disclosures](https://developers.google.com/ml-kit/android-data-disclosure) include app/device information and identifiers. Even without per-request cloud billing, distribution of the combined work under GPLv3 sections 6, 7 and 10 could not be established. No applicable exception, permission for unrestricted redistribution or corresponding SDK source was verified. Obtain legal clearance and resolve API 21–22 support before integration.

No SDK, translation UI pretending to work, model downloads, outbound translation, substitute endpoint or live translation test. A local status message explains the gate.

تفرض شروط Google قيودًا على الأجهزة ومتطلبات للإسناد وتوجد بيانات تشخيصية صادرة. لم يثبت توافق التوزيع مع GPL، والحد الأدنى للمكتبة أعلى من حد التطبيق. لم تُضف المكتبة ولا تُرسل نصوص للترجمة.
