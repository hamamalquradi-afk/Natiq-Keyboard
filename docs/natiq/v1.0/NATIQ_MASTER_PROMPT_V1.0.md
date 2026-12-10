# NATIQ SIMPLE FIRST — revision 1.3 / four-phase integration

مرجع التنفيذ الحالي: تفويض NATIQ-V1-MASTER-EXECUTION-001 (2026-12-10). فرع integration/natiq-v1.0-simple-first ينطلق من Preview دون دمج تلقائي. هذه أربع مراحل تنفيذ حصرية؛ ثماني مراحل P00–P07 و26 مهمة أدناه معرّفات تاريخية للتتبّع لا مراحل تنفيذ إضافية. لا قبول لـP00 ولا V1 بمجرد نجاح البناء.

F1 — تحسين الوظائف الأساسية الحالية: زر الإدخال، القواميس والاقتراحات، شريط الأدوات والقاموس الشخصي والإملاء؛ فحص المصدر واختبارات مركزة.
F2 — الترجمة عبر الإنترنت والحافظة وأدوات الكتابة: مزود واحد مرخّص، وترجمة بموافقة، وحافظة محمية، وثلاث لوحات مستقلة؛ تحقق من المزوّد والمهاجرات وسلوك الإدخال.
F3 — الثيمات والزخرفة والتخصيص وتجربة الاستخدام: توسيع الآليات الموجودة، ترخيص الموارد، RTL، النسخ الاحتياطي المشفر، واختبارات مركزة.
F4 — الدمج والأمان والأداء والتسليم: الفحص والتجميع المتكامل والتوقيع وقياسات الأداء والقبول الفعلي؛ لا نشر مستقر عند وجود مانع.

التغيير المحدد: UI-045 (زر Enter السياقي). 346 معرّفًا: 247 لـV1 و99 مؤجلة؛ لم يُحذف أو يُنقل أي معرّف. حقل execution_phase في السجل هو مرجع التوزيع. F1–F3: فحص المصدر واختبارات مركزة وتجميع عند الحاجة دون توزيع APK مستقل؛ F4: APK متكامل موثّق. لا مزود ترجمة مقبول قبل إثبات الترخيص والتكلفة والخصوصية والمعايير التشغيلية.

--- Historical Rev 1.2 record (policy conflicts are superseded above) ---

# NATIQ MASTER PROMPT — revision 1.2

المرجع الرسمي المقترح revision 1.2 | NATIQ SIMPLE FIRST | V1.0.0 ثم V2.0.0

345 معرفًا فريدًا (327 محفوظة + 18 جديدة)، 246 لـV1 و99 مؤجلة لـV2. ثماني مراحل V1 و26 مهمة. نطاق معتمد من المالك في المحادثة؛ ليس دليل تنفيذ أو قبول. هذا التعديل في PR مستقل؛ المرجع السابق في Git bdb2eeaff66d0603c4927c65e159a906c6a1e9b1. لا تعديل لـ PROJECT_STATUS.md أثناء عمل P00.

## سياسة النطاق
V1: لوحة مفاتيح كاملة مستقرة مستوحاة وظيفيًا من تمام دون نسخ مواردها. إعادة استخدام HeliBoard v4.2 وPreview المثبت، لا Whisper/GGML runtime أو نموذج AI أو تنزيل نموذج بواسطة ناطق أو ترجمة محلية. خدمة Android SpeechRecognizer حسب توفرها؛ إذا تعذرت يعرض السبب وتستمر الكتابة اليدوية. لا ضمان عمل الصوت بلا شبكة. V2: كل المعرفات المؤجلة محفوظة وغير مانعة لقبول V1، لا تنفيذ لها في V1. لا إعلانات أو تتبع أو اشتراك أو طلب دفع أو حساب للمستخدم. الأمان أولًا.

الترجمة عبر الإنترنت: مزود واحد فقط، اختيار الخدمة BLOCKED حتى إثبات الترخيص/شروط الاستخدام، العربية والإنجليزية في الاتجاهين، السرعة والحدود والخصوصية وتكلفة صفر وعدم طلب حساب أو مفتاح أو تنزيل للمستخدم. LibreTranslate مرشح مشروط بخادم مصرح؛ لا افتراض أن الخدمة العامة مجانية بلا قيود (https://docs.libretranslate.com/guides/api_usage/). لا API غير رسمي أو تجاوز قيود. النص المرسل فقط في وضع الترجمة بعد موافقة أو بطلب ترجمة المنسوخ. تقسيم النصوص الطويلة مع حفظ الترتيب والتنبيه عند تعذر الإكمال. الوصول للحافظة وفق Android: https://developer.android.com/about/versions/10/privacy/changes ؛ زر عائم اختياري بإذن، بديل داخل الحافظة/المشاركة عند القيود، لا تحايل.

التخطيطات: صفحات مستقلة عادية (AR/EN)، رموز عادية، كمبيوتر، برمجة، رياضيات. زر وضع واضح مثل 123/لوحات، محدد مباشر، العودة للتخطيط السابق مع اللغة والمؤشر. ليست مجرد أيقونات في شريط الأدوات. Ctrl/Alt/Shift/Esc/Tab/Delete/Home/End/PgUp/PgDn والأسهم والنسخ/القص/اللصق/تحديد الكل/تراجع/إعادة في صفحة الكمبيوتر؛ البرمجة أقواس وأشرطة وعوامل؛ الرياضيات + − × ÷ = ≠ ≤ ≥ √ π ∑ ∫ ∞. توافق الاختصارات حسب التطبيق المستقبل، لا ضمان غير مدعوم.

الثيمات: 500 فريدة مرخصة فعلية، 350 ثابتة و150 متحركة، 12 ثابتة مدمجة، 338 ثابتة و150 متحركة تنزيل اختياري، 30 تصنيفًا. لا تحميل نماذج ترجمة/AI؛ تنزيل الثيمات اختياري مختلف. ثيم NATIQ Default الحالي محمي. الحركة خفيفة وتوقف عند إخفاء IME/حرارة/بطارية. لا موارد ملكية من تمام.

القواميس: أعِد استخدام Preview V0.1.1 بعد تحقق القبول؛ الأرقام المثبتة في سجل CI 454477 عربي و189198 إنجليزي (منها 29735 إضافة)، لا خلط بين حجم المفردات وعدد الاقتراحات. صف واحد RTL/LTR، 3–10 و20 و50 وAUTO ضمن الحد المفيد الآمن؛ لا حشو أو إعادة نتائج قديمة. اختبر التمرير والاختيار فعليًا. لا إعادة استيراد أو محرك موازٍ إن كانت النتائج كافية.

الحافظة محلية مشفرة وقابلة للقفل، لا حد اصطناعي ضمن التخزين، لا حفظ أو تعلم بيانات حساسة. النسخ الاحتياطي محلي مشفر، المزامنة المؤجلة. النصوص والخطوط: زخرفة Unicode قابلة للإدراج، خط واجهة IME لا يفرض خطًا على التطبيق المستقبل.

## ROLE / MISSION
Act as senior Android IME engineer, Git/CI engineer and QA/security lead. Execute actual authorized actions in hamamalquradi-afk/Natiq-Keyboard only. applicationId com.natiq.keyboard. GPL-3.0 and upstream license notices. Read AGENTS.md, current PROJECT_STATUS.md, this README, all four references and JSON. Use JSON release and task fields as canonical scope; preserve all 327 legacy IDs and new IDs. Current V1 count 246; V2 99 explicitly deferred. Do not introduce Whisper, GGML, VAD model, AI runtime, local translation, model download manager or cloud AI in V1. System speech provider only; online translation is a separate approved single adapter and requires verified free authorized provider, no user login or subscription. Preserve working Preview voice/typing/theme/clipboard/dictionaries. No paid services, no forced push, no unsafe credentials, no telemetry or ads. Do not submit AI-generated upstream PRs against upstream policy.

## Execution loop
Inspect actual branch/PR/CI/artifact and first unaccepted V1 task; P00 acceptance still required for official phases. Reuse existing code and accepted Preview work; no automatic Preview merge. Test targeted changes and full regressions at phase gates. No test disabling or unverified PASS. One logical PR per work package, conflict-safe. Keep actual execution checkpoint under its current owner; no new duplicate engineering documents. Record branch, SHA, tests, blockers, artifact, size, hash, signature, physical device vs emulator. Sign stable releases with persistent key, preserve user data. Never claim future execution or estimates as delivered results.

## جرد إعادة الاستخدام (فحص Preview 9650a306a24e4ab6e04ee44cee2889c90f94bb88)
- NatiqVoice.kt، LatinIME وInputLogic وRichInputConnection: مسار الصوت والإدراج القائم؛ حماية جلسات الهاتف.
- DictionaryFactory.kt، DictionaryInfoUtils.kt، DictionaryFacilitatorImpl.kt، Suggest.kt، SuggestedWords.java، SuggestionStripView.kt وJNI: قواميس واقتراحات؛ لا محرك ثانٍ.
- ToolbarUtils.kt، ToolbarKeysCustomizer.kt، ToolbarScreen.kt: تخصيص الأدوات موجود في المصدر، يحتاج تحقق وتحسين.
- ClipboardHistoryManager.kt، ClipboardDao.kt، ClipboardHistoryView.kt وClipboardAdapter.kt: توسيع الحافظة والقفل والبحث والمجلدات؛ لا إعادة إنشاء النواة.
- PersonalDictionaryScreen.kt وTextCorrectionScreen.kt: إعادة استعمال الإعدادات والقاموس الشخصي.
- KeyboardSwitcher.java، KeyboardState.kt، KeyboardLayoutSet.kt وassets/layouts/symbols وmore_symbols وnumpad: مسار تبديل التخطيطات موجود؛ إضافة صفحات مستقلة للكمبيوتر/البرمجة/الرياضيات وتحكم رجوع.
- KeyboardTheme.kt، Theme.kt، ColorThemePickerDialog.kt، FloatingKeyboardUtils.kt وEmojiSearchActivity.kt وRecentEmojis.kt وBackupRestorePreference.kt: إعادة استعمال المكونات؛ وجود الملف لا يعني قبول الوظيفة. الزخرفة، مكتبة 500 ثيم، محرك ترجمة ونافذة النسخ للترجمة تحتاج تطويرًا واختبارًا.

## عقود التنفيذ
IME/EditorBridge وInputConnection فقط؛ نتائج الصوت/الترجمة تحمل sessionId + revision، إلغاء النتائج القديمة، حفظ النص السابق وتعديلات المستخدم. OnlineTranslation adapter واحد، لا طلب عند كل حرف بلا debounce أو خارج الوضع. PrivacyGate قبل الشبكة والتعلم والتخزين. Android Keystore، تخزين مشفر محلي، نسخ مشفرة. عمليات ثقيلة خارج main thread، bounded queues، lazy init، no leaked audio. لا مكتبات جديدة بلا حاجة؛ الإبقاء على Views وCompose الموجودة دون إعادة تصميم. أهداف p95: فتح دافئ <300ms، ضغطة <50ms، اقتراح <100ms، بدء الصوت بعد الإذن <500ms حيث يسمح المزود؛ ترجمة قصيرة هدف <1s عندما تسمح الشبكة، قياس لا ضمان. التوافق والتوقيع الثابت والـABI والسجل الفعلي إلزامية.

## مصدر الحالة
P00 PR #1 Draft غير مقبول، لا يتجاوز gate. Preview run 48637101174: بناء وتوقيع وoffline Android 12 ناجحة، 184 JVM tests / 5 failures؛ التشغيل overall failure. لا قبول إنتاجي ولا دمج تلقائي. التوقيع بين Preview قد يختلف؛ تحقق قبل الترقية.

## V1 roadmap
## P00 | استعادة المصدر والبناء الأصلي
الإصدار: Baseline | شرط البدء: BLOCKED وفق آخر تقرير؛ تحقق من الحالة الحية قبل التنفيذ.

### P00-T001
استئناف النقل إلى Codespaces أو قناة Git مصادق عليها؛ استخدم الحزمة الأصلية. افحص SHA-256 وgit bundle verify وgit fsck --full.

النطاق: —

الدليل: مطابقة main والشجرة والوسم، ثم رفع ذري بلا force؛ تحقق من remote.

### P00-T002
افحص Workflow الموجود ونسخ JDK/SDK/NDK/Gradle المثبتة. شغّل البناء والاختبارات الأصلية دون تغيير الهوية.

النطاق: —

الدليل: CI ناجح، APK موقّع Debug، نتائج الاختبارات وArtifact محفوظة.

### P00-T003
ثبّت خط الأساس: قياس حجم APK واختبار فتح الكيبورد والكتابة العربية والإنجليزية على هاتف أو محاكي.

النطاق: —

الدليل: سجل Commit وRun وSHA-256 وقيود اختبار الجهاز.

بوابة الانتقال: لا تبدأ P01 حتى يثبت رفع المصدر والوسم المطابقان ونجاح البناء والاختبارات. إن تعذر اختبار هاتف فعلي، يسجل منفصلًا ولا يدّعى نجاحه.

## P01 | هوية ناطق والخصوصية والأساس
الإصدار: V0.1.0 | P00 مقبولة. تثبيت الهوية والثيم المعتمد دون إعادة كتابة المصدر؛ بوابة خصوصية ومسار إدخال وقياس أساس.

### P01-T011
إعادة استخدام هوية وثيم Preview بعد مراجعة الدمج

النطاق: UI-001, THEME-048

الدليل: هوية مثبتة وكتابة AR/EN دون تراجع أو تخزين حساس.

### P01-T012
PrivacyGate وتشفير وتفضيلات آمنة دون تتبع

النطاق: DICT-021, SEC-002, SEC-003, SEC-006, SEC-023, SEC-024, SEC-025, SEC-026, SEC-027, SEC-030, SEC-032

الدليل: هوية مثبتة وكتابة AR/EN دون تراجع أو تخزين حساس.

### P01-T013
قياس فتح IME والاستجابة والاقتراحات

النطاق: PERF-001, PERF-002, PERF-003, PERF-004

الدليل: هوية مثبتة وكتابة AR/EN دون تراجع أو تخزين حساس.

بوابة الانتقال: هوية مثبتة وكتابة AR/EN دون تراجع أو تخزين حساس.

## P02 | الصوت عبر Android والترجمة عبر الإنترنت
الإصدار: V0.2.0 | P01 مقبولة. استفد من NatiqVoice الحالي ومزود واحد موثوق؛ لا نموذج AI.

### P02-T021
إعادة استخدام SpeechRecognizer والنتائج المباشرة والنهائية

النطاق: VOICE-001, VOICE-002, VOICE-012, VOICE-013

الدليل: اختبار الإملاء على جهاز فعلي والترجمة AR↔EN الموثقة مع اختبار الشبكة والخصوصية. غياب مزود قانوني مجاني BLOCKED.

### P02-T022
جلسات وصمت وتعديل النص وحماية الميكروفون

النطاق: VOICE-003, VOICE-004, VOICE-005, VOICE-006, VOICE-007, VOICE-008, VOICE-014, SEC-009, SEC-010, SEC-011, SEC-012, SEC-013, SEC-015, PERF-020, PERF-027, PERF-028, PERF-029, PERF-031, PERF-033, VOICE-015

الدليل: اختبار الإملاء على جهاز فعلي والترجمة AR↔EN الموثقة مع اختبار الشبكة والخصوصية. غياب مزود قانوني مجاني BLOCKED.

### P02-T023
بوابة اعتماد مزود واحد + الترجمة الفورية والصوتية

النطاق: SEC-004, SEC-016, SEC-019, SEC-020, SEC-021, SEC-022, TRANS-001, TRANS-002, TRANS-003, TRANS-006, TRANS-008

الدليل: اختبار الإملاء على جهاز فعلي والترجمة AR↔EN الموثقة مع اختبار الشبكة والخصوصية. غياب مزود قانوني مجاني BLOCKED.

### P02-T024
النسخ للترجمة والزر العائم والنصوص الطويلة

النطاق: TRANS-004, TRANS-005, TRANS-007

الدليل: اختبار الإملاء على جهاز فعلي والترجمة AR↔EN الموثقة مع اختبار الشبكة والخصوصية. غياب مزود قانوني مجاني BLOCKED.

بوابة الانتقال: اختبار الإملاء على جهاز فعلي والترجمة AR↔EN الموثقة مع اختبار الشبكة والخصوصية. غياب مزود قانوني مجاني BLOCKED.

## P03 | القواميس والاقتراحات والتصحيح
الإصدار: V0.3.0 | P02 مقبولة. استفد من Preview V0.1.1 بعد مراجعة الاختبارات؛ لا إعادة بناء القواميس.

### P03-T031
تصحيح إملائي بقواعد بسيطة وقاموس

النطاق: LANG-001, LANG-002, LANG-003, LANG-004, LANG-005, LANG-007

الدليل: تثبيت نظيف دون شبكة؛ نتائج حديثة AR/EN؛ اختبار حقيقي للتمرير والاختيار؛ قياس الجودة وp95.

### P03-T032
القاموس الشخصي والتعلم والاختصارات

النطاق: DICT-005, DICT-006, DICT-007, DICT-008, DICT-014, DICT-015, DICT-016

الدليل: تثبيت نظيف دون شبكة؛ نتائج حديثة AR/EN؛ اختبار حقيقي للتمرير والاختيار؛ قياس الجودة وp95.

### P03-T033
القواميس العربية والإنجليزية المدمجة وفحص تراخيص وهاش

النطاق: DICT-001, DICT-002, DICT-003, DICT-004, DICT-009, DICT-010, DICT-011, DICT-012, DICT-013

الدليل: تثبيت نظيف دون شبكة؛ نتائج حديثة AR/EN؛ اختبار حقيقي للتمرير والاختيار؛ قياس الجودة وp95.

### P03-T034
اقتراحات وسياق وتمرير واختيار وتفضيلات

النطاق: DICT-017, DICT-019, UI-010, UI-011, UI-036, DICT-022

الدليل: تثبيت نظيف دون شبكة؛ نتائج حديثة AR/EN؛ اختبار حقيقي للتمرير والاختيار؛ قياس الجودة وp95.

بوابة الانتقال: تثبيت نظيف دون شبكة؛ نتائج حديثة AR/EN؛ اختبار حقيقي للتمرير والاختيار؛ قياس الجودة وp95.

## P04 | الحافظة والأدوات والتخطيطات
الإصدار: V0.4.0 | P03 مقبولة. إعادة استخدام الواجهات الأصلية.

### P04-T041
حافظة محلية متقدمة مشفرة وقفل ومجلدات وقوالب

النطاق: CLIP-001, CLIP-002, CLIP-003, CLIP-004, CLIP-005, CLIP-006, CLIP-007, CLIP-008, CLIP-009, CLIP-010, CLIP-011, CLIP-012, CLIP-017, CLIP-018, CLIP-019, CLIP-020, CLIP-021, CLIP-023, CLIP-024, CLIP-025, SEC-001, SEC-005, CLIP-026

الدليل: كل التخطيطات والتبديل والعودة تعمل؛ الحافظة آمنة؛ لا تراجع بالكتابة.

### P04-T042
شريط أدوات قابل للتخصيص وزخرفة وإيموجي وتفضيلات

النطاق: UI-002, UI-003, UI-004, UI-005, UI-006, UI-007, UI-008, UI-009, UI-012, UI-022, UI-028, UI-029, UI-030, UI-031, UI-034, UI-041, UI-042, UI-043

الدليل: كل التخطيطات والتبديل والعودة تعمل؛ الحافظة آمنة؛ لا تراجع بالكتابة.

### P04-T043
تخطيطات كمبيوتر وبرمجة ورياضيات مستقلة، إيماءات وتحكم

النطاق: UI-013, UI-014, UI-015, UI-016, UI-017, UI-018, UI-019, UI-020, UI-021, UI-023, UI-024, UI-025, UI-026, UI-027, UI-032, UI-035, UI-037, UI-038, UI-039, UI-040

الدليل: كل التخطيطات والتبديل والعودة تعمل؛ الحافظة آمنة؛ لا تراجع بالكتابة.

بوابة الانتقال: كل التخطيطات والتبديل والعودة تعمل؛ الحافظة آمنة؛ لا تراجع بالكتابة.

## P05 | الثيمات والنسخ الاحتياطي والأداء
الإصدار: V0.5.0 | P04 مقبولة. محرر بسيط ومكتبة فعلية دون نماذج AI.

### P05-T051
مكتبة 500 ثيم مرخص 350 ثابتًا و150 متحركًا و30 تصنيفًا ومحرر

النطاق: THEME-001, THEME-002, THEME-003, THEME-004, THEME-005, THEME-006, THEME-007, THEME-008, THEME-009, THEME-010, THEME-011, THEME-012, THEME-013, THEME-014, THEME-015, THEME-016, THEME-017, THEME-018, THEME-019, THEME-020, THEME-021, THEME-022, THEME-023, THEME-024, THEME-025, THEME-026, THEME-027, THEME-028, THEME-029, THEME-030, THEME-031, THEME-032, THEME-033, THEME-034, THEME-035, THEME-036, THEME-037, THEME-038, THEME-039, THEME-040, THEME-041, THEME-042, THEME-043, THEME-044, THEME-045, THEME-046, THEME-047, THEME-069, THEME-070, THEME-071, THEME-072, THEME-073, THEME-074

الدليل: 500 حزمة فريدة مرخصة وفهرس صالح؛ استعادة محلية؛ لا أعطال مانعة أو أداء متراجع.

### P05-T052
نسخ احتياطي مشفر محلي واستعادة وسلامة الموارد

النطاق: CLIP-013, CLIP-014, CLIP-015, UI-033, SEC-007, SEC-008, SEC-028, SEC-029, SEC-031, PERF-035, UI-044

الدليل: 500 حزمة فريدة مرخصة وفهرس صالح؛ استعادة محلية؛ لا أعطال مانعة أو أداء متراجع.

### P05-T053
أداء وذاكرة وبطارية وتوافق واختبار الثيمات

النطاق: PERF-005, PERF-007, PERF-008, PERF-009, PERF-010, PERF-012, PERF-013, PERF-015, PERF-016, PERF-018, PERF-019, PERF-021, PERF-022, PERF-023, PERF-024, PERF-025, PERF-026, PERF-032, PERF-034, PERF-037, PERF-038, PERF-039, PERF-041, PERF-042, PERF-043, PERF-045, PERF-046, PERF-047, PERF-048, THEME-060, THEME-061, THEME-062, THEME-063, THEME-064, THEME-065, THEME-066, THEME-067, THEME-068

الدليل: 500 حزمة فريدة مرخصة وفهرس صالح؛ استعادة محلية؛ لا أعطال مانعة أو أداء متراجع.

بوابة الانتقال: 500 حزمة فريدة مرخصة وفهرس صالح؛ استعادة محلية؛ لا أعطال مانعة أو أداء متراجع.

## P06 | Beta واختبار V1 الشامل
الإصدار: V0.9.0 | P05 مقبولة. لا اختبار AI المؤجل شرطًا على V1.

### P06-T061
اختبر جميع معرفات V1 ومجموعات المالك الأربعين

النطاق: ALL:V1

الدليل: لا عيوب مانعة؛ نتائج مثبتة لكل V1، ولا ادعاء قبول V2.

### P06-T062
اختبر Android 12 ARM64 وجهازًا محدود الموارد وإصدارًا حديثًا وحد API

النطاق: ALL:V1

الدليل: لا عيوب مانعة؛ نتائج مثبتة لكل V1، ولا ادعاء قبول V2.

### P06-T063
إغلاق العيوب والانحدار والتحقق من الحزمة

النطاق: ALL:V1

الدليل: لا عيوب مانعة؛ نتائج مثبتة لكل V1، ولا ادعاء قبول V2.

بوابة الانتقال: لا عيوب مانعة؛ نتائج مثبتة لكل V1، ولا ادعاء قبول V2.

## P07 | الإصدار المستقر
الإصدار: V1.0.0 | P06 مقبولة. قبول المالك للأداء والاستخدام اليومي.

### P07-T071
القبول النهائي لجميع معرفات V1 فقط

النطاق: ALL:V1

الدليل: جميع V1 PASS بأدلة أو تغيير نطاق صريح من المالك؛ V2 مؤجلة وليست FAIL؛ لا مفتاح أو اشتراك مطلوب.

### P07-T072
توقيع Release ثابت وهاش وتراخيص ومصدر مطابق

النطاق: ALL:V1

الدليل: جميع V1 PASS بأدلة أو تغيير نطاق صريح من المالك؛ V2 مؤجلة وليست FAIL؛ لا مفتاح أو اشتراك مطلوب.

### P07-T073
التسليم والتحقق من الترقية والرجوع وتوثيق نقطة V2

النطاق: ALL:V1

الدليل: جميع V1 PASS بأدلة أو تغيير نطاق صريح من المالك؛ V2 مؤجلة وليست FAIL؛ لا مفتاح أو اشتراك مطلوب.

بوابة الانتقال: جميع V1 PASS بأدلة أو تغيير نطاق صريح من المالك؛ V2 مؤجلة وليست FAIL؛ لا مفتاح أو اشتراك مطلوب.

## V2 deferred
- V2-LANGUAGE: LANG-006, LANG-008, LANG-009, LANG-010, DICT-018, CLIP-022
- V2-SPEECH: VOICE-009, VOICE-010, VOICE-011, MODEL-001, MODEL-002, MODEL-003, MODEL-004, MODEL-005, MODEL-006, MODEL-007, MODEL-008, MODEL-009, MODEL-010, MODEL-011, MODEL-012, MODEL-013, MODEL-014, MODEL-015, MODEL-016, MODEL-017, MODEL-018, SEC-014, PERF-006, PERF-011, PERF-014, PERF-017, PERF-030, PERF-036, PERF-040, PERF-044
- V2-SYNC: DICT-020, CLIP-016, SEC-017, SEC-018
- V2-COMMANDS: CMD-001, CMD-002, CMD-003, CMD-004, CMD-005, CMD-006, CMD-007, CMD-008, CMD-009, CMD-010, CMD-011, CMD-012, CMD-013, CMD-014, CMD-015, CMD-016, CMD-017, CMD-018, CMD-019, CMD-020, CMD-021, CMD-022, CMD-023, CMD-024, CMD-025, CMD-026, CMD-027, CMD-028, CMD-029, CMD-030, CMD-031, CMD-032, CMD-033, CMD-034, CMD-035, CMD-036, CMD-037, CMD-038, CMD-039, CMD-040, CMD-041, CMD-042, CMD-043, CMD-044, CMD-045, CMD-046, CMD-047, CMD-048
- V2-VOICE-UI: THEME-049, THEME-050, THEME-051, THEME-052, THEME-053, THEME-054, THEME-055, THEME-056, THEME-057, THEME-058, THEME-059

Execute only V1 until stable acceptance; do not implement deferred scope to unblock V1. If provider unavailable, report BLOCKED; do not use private/reverse-engineered endpoint, hidden key or paid service. Preserve prior requirements in JSON/history. Final delivery requires 246 V1 requirements accepted with evidence or explicit owner change, and no unresolved critical security defects.