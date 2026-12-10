# NATIQ_ACCEPTANCE_CRITERIA V1.1

NATIQ SIMPLE FIRST | Target app V1.0.0 | Approved 2026-12-10

**Active revision**: 327 canonical requirements, 26 tasks, 8 phases. Inherits all unaffected content from [V1.0 original](../v1.0/NATIQ_ACCEPTANCE_CRITERIA_V1.0.txt). This delta and the consolidated [JSON](NATIQ_REQUIREMENTS_V1.1.json) supersede prior counts/defaults/scope only where explicitly changed; no other baseline content is deleted. Historical V1.0 is read-only. P00 is unchanged. No implementation or acceptance is claimed.

## Acceptance delta
Every baseline ID retains acceptance except explicit UI-010/UI-011 revisions. Approval checks mapped to existing IDs are mandatory additions, not separate canonical IDs. Use parameterized tests and fixture manifests; validate real packages and rights before release.

| Approval / canonical | Test class | Expected evidence |
|---|---|---|
| THEME-APP-001 / THEME-001 | I | توفر مكتبة مجانية فعلية تضم 500 حزمة فريدة عند الإصدار النهائي |
| THEME-APP-002 / THEME-002 | I | تظهر التصنيفات الثلاثون المعتمدة وكل منها غير فارغ |
| THEME-APP-003 / THEME-003 | I | تطبيق صورة ورسمة أصلية مع وضوح الحروف |
| THEME-APP-004 / THEME-004 | I | تطبيق حزمة من كل نوع والتحقق من الحصص النهائية |
| THEME-APP-005 / THEME-005 | I | الجديدة حسب التاريخ والشائعة بقائمة تحريرية دون تتبع |
| THEME-APP-006 / THEME-006 | I | بحث بالاسم العربي والإنجليزي يعيد نتائج مطابقة |
| THEME-APP-007 / THEME-007 | I | تصفية حسب التصنيف وثابت أو متحرك دون نتائج مخالفة |
| THEME-APP-008 / THEME-008 | I | إلغاء المعاينة لا يغير الثيم النشط |
| THEME-APP-009 / THEME-009 | I | تطبيق حزمة محملة بنقرة دون تغيير التخطيط |
| THEME-APP-010 / THEME-010 | I | تنزيل الحزمة المختارة فقط والانقطاع لا يفسد الثيم النشط |
| THEME-APP-011 / THEME-011 | I | إظهار الحجم المطابق للفهرس قبل التنزيل |
| THEME-APP-012 / THEME-012 | I | تطبيق حزمة محملة في وضع الطيران |
| THEME-APP-013 / THEME-013 | I | تحرير مساحة الحزمة غير النشطة مع حماية الافتراضي |
| THEME-APP-014 / THEME-014 | I | إضافة وإزالة مفضلة واستمرارها بعد إعادة التشغيل |
| THEME-APP-015 / THEME-015 | I | استعادة الثيم بعد إعادة تشغيل IME أو بديل آمن |
| THEME-APP-016 / THEME-016 | I | تحديث فهرس موثوق يظهر حزمة جديدة دون APK جديد |
| THEME-APP-017 / THEME-017 | I | عرض إطارات مختلفة في جلسة نشطة |
| THEME-APP-018 / THEME-018 | I | تشغيل دورتين متتاليتين دون تسرب |
| THEME-APP-019 / THEME-019 | I | ظهور مؤثر النيون دون إخفاء النص |
| THEME-APP-020 / THEME-020 | I | عرض الجزيئات بحد آمن دون اعتراض اللمس |
| THEME-APP-021 / THEME-021 | I | تشغيل المؤثرين وإيقافهما |
| THEME-APP-022 / THEME-022 | I | عرض المؤثرين مع وضوح المفاتيح |
| THEME-APP-023 / THEME-023 | I | ظهور مؤثر الضغط دون تغيير النص أو تأخير يتجاوز هدف الأداء |
| THEME-APP-024 / THEME-024 | I | تغير اللون والحواف بصريًا مع ثبات مناطق اللمس |
| THEME-APP-025 / THEME-025 | I | عرض الحركة وإيقافها عند إغلاق المعاينة |
| THEME-APP-026 / THEME-026 | I | تغيير السرعة وحفظها ضمن حدود آمنة |
| THEME-APP-027 / THEME-027 | I | تغيير عدد المؤثرات ضمن حدود آمنة |
| THEME-APP-028 / THEME-028 | I | إظهار البديل الثابت وإيقاف جدولة الإطارات |
| THEME-APP-029 / THEME-029 | I | تعطيل جميع الحركات مع استمرار الكتابة |
| THEME-APP-030 / THEME-030 | I | إنشاء وحفظ وتطبيق ثيم جديد |
| THEME-APP-031 / UI-004 | I | اختيار صورة عبر منتقي النظام وتطبيقها محليًا |
| THEME-APP-032 / THEME-031 | I | استيراد صورة متحركة آمنة ودعم بديل ثابت |
| THEME-APP-033 / THEME-032 | I | تعديل نسخة دون تغيير الأصل |
| THEME-APP-034 / THEME-033 | I | تطابق القص والمعاينة والتطبيق في الاتجاهين |
| THEME-APP-035 / THEME-034 | I | تغيير الشفافية وحفظها |
| THEME-APP-036 / THEME-035 | I | تغيير السطوع مع المقروئية |
| THEME-APP-037 / THEME-036 | I | تمويه ظاهر دون إعادة معالجة ثقيلة عند كل ضغطة |
| THEME-APP-038 / UI-003 | I | تعديل ألوان المفاتيح دون تغيير التخطيط |
| THEME-APP-039 / THEME-037 | I | تغيير الشفافية مع ثبات اللمس |
| THEME-APP-040 / THEME-038 | I | تغيير ألوان الحروف والرموز استقلالًا مع المقروئية |
| THEME-APP-041 / THEME-039 | I | تغيير الحجم ونوع الخط المرخص مع سلامة العربية |
| THEME-APP-042 / THEME-040 | I | تغيير الحواف والظلال دون خلل في اللمس |
| THEME-APP-043 / THEME-041 | I | تغيير اللون مع استمرار الأدوات |
| THEME-APP-044 / THEME-042 | I | تغيير اللون مع قابلية القراءة والسحب |
| THEME-APP-045 / THEME-043 | I | تغيير مظهر الميكروفون والحذف والإدخال دون وظائفها |
| THEME-APP-046 / THEME-044 | I | لا حد عددي اصطناعي ومعالجة نفاد التخزين |
| THEME-APP-047 / THEME-045 | I | تعديل وحذف نسخة شخصية دون التأثير على الأصل |
| THEME-APP-048 / THEME-046 | I | تبادل حزمة الثيم وأصوله المسموحة وتطابق المظهر |
| THEME-APP-049 / THEME-047 | I | مشاركة حزمة عبر Android Sharesheet دون أسرار أو أصول غير مرخصة |
| THEME-APP-050 / UI-034 | I | الرجوع إلى NATIQ Default دون حذف بيانات المستخدم |
| THEME-APP-051 / THEME-048 | I | تثبيت جديد يعرض تصميم ناطق المعتمد مع تخطيطات HeliBoard |
| THEME-APP-052 / UI-001 | I | تطابق قائمة التخطيطات واللغات الأصلية |
| THEME-APP-053 / UI-002 | I | تبديل مظهر النظام يغير الثيم التكيفي |
| THEME-APP-054 / SEC-009 | I | مؤشر واضح أثناء الاستماع ويختفي بعد الإيقاف |
| THEME-APP-055 / THEME-049 | I | طي صفوف المفاتيح مع بقاء تحكم ظاهر وجلسة مصرح بها |
| THEME-APP-056 / THEME-050 | I | ظهور الميكروفون والإنهاء والحذف واللغة وإظهار اللوحة |
| THEME-APP-057 / THEME-051 | I | شريط جانبي داخل المساحة المصرح بها أو بديل مصغر ظاهر عند قيود النظام |
| THEME-APP-058 / THEME-052 | I | تبديل الموضع وحفظه دون حجب المحتوى خارج الصلاحية |
| THEME-APP-059 / THEME-053 | I | لا التقاط أثناء الإيقاف المؤقت ولا تكرار بعد الاستئناف |
| THEME-APP-060 / THEME-054 | I | حذف الجزء الأخير في الحقل نفسه دون التأثير في نص آخر |
| THEME-APP-061 / THEME-055 | I | تبديل اللغة دون فقد النص |
| THEME-APP-062 / THEME-056 | I | عودة الصفوف السابقة بنقرة دون تغيير الحقل |
| THEME-APP-063 / THEME-057 | I | استمرار الجلسة داخل IME المرئي والتوقف عند فقد الحقل أو القفل أو الإذن |
| THEME-APP-064 / THEME-058 | I | تكرار الطي والإظهار دون حذف أو تكرار النص |
| THEME-APP-065 / THEME-059 | I | تطابق المظهر في الوضعين مع وضوح التحكم |
| THEME-APP-066 / THEME-060 | I | قياس انخفاض حجم الأصول مع جودة ومقروئية مناسبة |
| THEME-APP-067 / THEME-061 | I | 12 حزمة ثابتة مدمجة والبقية منفصلة قابلة للتنزيل |
| THEME-APP-068 / THEME-062 | I | عدم تحميل المكتبة كاملة في RAM وتحميل المعاينات عند الطلب |
| THEME-APP-069 / THEME-063 | I | توقف الإطارات والموقتات عند إخفاء IME |
| THEME-APP-070 / THEME-064 | I+P | محاكاة بطارية منخفضة توقف المؤثرات مع استمرار الكتابة |
| THEME-APP-071 / THEME-065 | I+P | بديل ثابت عند تفعيل توفير الطاقة |
| THEME-APP-072 / THEME-066 | I+P | تخفيض الحركة أو إيقافها عند حرارة مرتفعة |
| THEME-APP-073 / THEME-067 | I+P | خفض FPS أو بديل ثابت دون تراجع زمن الاستجابة |
| THEME-APP-074 / THEME-068 | I+P | تحرير الأصول القديمة بعد تبديل الثيمات دون نمو غير محدود |
| THEME-APP-075 / THEME-069 | I | اختبار خلفيات ساطعة وداكنة مع طبقة تباين آمنة |
| THEME-APP-076 / THEME-070 | I | رفض checksum خاطئ أو ملف تالف أو مسار استخراج غير آمن |
| THEME-APP-077 / THEME-071 | I | سجل مصدر وترخيص لكل أصل ورفض غير المرخص |
| THEME-APP-078 / THEME-072 | I | رفض ملفات التنفيذ والسكربتات والمخططات غير المسموحة |
| THEME-APP-079 / THEME-073 | I | لا إعلانات أو اشتراك أو دفع إلزامي في المكتبة |
| THEME-APP-080 / THEME-074 | I | مطابقة خريطة المفاتيح ومناطق اللمس والوظائف قبل وبعد |

- **UI-010** (U+I+P): مع مصدر يتيح 50 اقتراحًا فريدًا صالحًا تظهر في صف واحد قابل للتمرير ويصل المستخدم للأول والأخير؛ اختبار RTL/LTR واختيار أي كلمة دون فقد الحقل أو تجمد؛ لا اختلاق أو تكرار لبلوغ العدد؛ احترام زمن عرض الاقتراحات الأصلي.
- **UI-011** (U+I+P): اختبر 3–10 و20 و50 وAUTO؛ يطبق الحد المختار على النتائج الفعلية، AUTO يحدد ميزانية تكيفية لا تقل عن 50 حين توفر المحرك والموارد ذلك، ولا توجد حشوة أو تكرارات؛ حفظ الاختيار، تحميل كسول، ترتيب حسب الصلة، وعدم تعطيل الخصوصية.
- **CLIP-026** (I): افتح الحافظة من زر واضح داخل IME، اختر عنصرًا وأدرجه، وأغلقها للعودة إلى اللوحة دون فقد النص؛ تبقى كل وظائف الحافظة الأصلية وضوابط الخصوصية؛ المطابقة البصرية للصورة مؤجلة إلى إتاحة المرجع.

Final manifest: 500 unique IDs, 350 static and 150 animated, 30 nonempty categories, verified files/hashes/licenses; verify representative rendering and all package validation; report actual evidence only. No release with missing assets or unaccepted requirements.
