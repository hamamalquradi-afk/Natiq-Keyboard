# NATIQ_ARCHITECTURE V1.1

NATIQ SIMPLE FIRST | Target app V1.0.0 | Approved 2026-12-10

**Active revision**: 327 canonical requirements, 26 tasks, 8 phases. Inherits all unaffected content from [V1.0 original](../v1.0/NATIQ_ARCHITECTURE_V1.0.txt). This delta and the consolidated [JSON](NATIQ_REQUIREMENTS_V1.1.json) supersede prior counts/defaults/scope only where explicitly changed; no other baseline content is deleted. Historical V1.0 is read-only. P00 is unchanged. No implementation or acceptance is claimed.

## Architecture delta
- إعادة استخدام HeliBoard Themes/Settings/Layouts/Toolbar/Clipboard وطبقة الاقتراحات، وWhisper.cpp وSessionController وPrivacyGate وResourceGovernor. الأسماء ThemeCatalog/Store/Package/Editor/Preview/Renderer/VoiceUI مسؤوليات منطقية لا وحدات جديدة إجبارية.
- فهرس JSON ثابت المخطط: id, schemaVersion, primaryCategory, tags, type, sizeBytes, sha256, source/license/attribution, thumbnail, assets, staticFallback, palette, font, keyAppearance, allowlisted effects. تنزيل HTTPS من مستودع/GitHub Releases موثوق مع فهرس مثبت أو موقع ومراجعة سلامة؛ لا روابط عشوائية أو كود بعيد. تحقق من التجزئة والحجم والأبعاد وعدد الإطارات والحجم بعد فك الضغط قبل القراءة؛ منع traversal/symlinks وتنفيذ الملفات. تحديث ذري وبديل آمن.
- WebP/PNG للثابت؛ Animated WebP على الإصدارات المدعومة مع fallback ثابت على الأجهزة غير الداعمة؛ Canvas/VectorDrawable للمؤثرات الخفيفة، لا محرك ألعاب أو فيديو مستقل. تحميل خارج UI، thumbnails صغيرة، render للثيم النشط فقط؛ إيقاف الحركة عند hide/low battery/power saver/thermal pressure، FPS تكيفي.
- VoiceUI NORMAL / LISTENING_FULL / LISTENING_COMPACT / PAUSED / ENDED، نفس جلسة الإدخال ونفس مؤشر التسجيل؛ طي الصفوف داخل IME لا إخفاء الجلسة خلف التطبيقات. استرجاع لوحة المفاتيح دون فقد أو تكرار.
- اقتراحات: reuse dictionary/candidate pipeline؛ قائمة أفقية واحدة virtualized/recycled، dedupe وترتيب الصلة، أول النتائج فورًا ثم دفعات غير حاجبة مع إلغاء النتائج القديمة عند تغير النص، AUTO ميزانية تكيفية. لا توليد سحابي تلقائي لأجل ملء العدد. 
- الحافظة: reuse ClipboardStore وPrivacyGate؛ زر في Toolbar يبدل محتوى IME إلى لوحة الحافظة ثم يرجع. لا صلاحيات زائدة أو نسخ حساسة. المرجع البصري عند توفره.
- تخصيص محلي عبر منتقي الصور/الملفات، تصدير ومشاركة بإجراء صريح فقط، لا رفع الصور الشخصية تلقائيًا.

## Mapping
| Canonical ID | Component | Task |
|---|---|---|
| THEME-001 | ThemeCatalog | P04-T042 |
| THEME-002 | ThemeCatalog | P04-T042 |
| THEME-003 | ThemeRenderer | P04-T042 |
| THEME-004 | ThemeRenderer | P04-T042 |
| THEME-005 | ThemeCatalog | P04-T042 |
| THEME-006 | ThemeCatalog | P04-T042 |
| THEME-007 | ThemeCatalog | P04-T042 |
| THEME-008 | ThemePreview | P04-T042 |
| THEME-009 | ThemeRenderer | P04-T042 |
| THEME-010 | ThemeDownload | P04-T042 |
| THEME-011 | ThemeCatalog | P04-T042 |
| THEME-012 | ThemeStore | P04-T042 |
| THEME-013 | ThemeStore | P04-T042 |
| THEME-014 | ThemeStore | P04-T042 |
| THEME-015 | ThemeStore | P04-T042 |
| THEME-016 | ThemeCatalog | P04-T042 |
| THEME-017 | ThemeRenderer | P04-T042 |
| THEME-018 | ThemeRenderer | P04-T042 |
| THEME-019 | ThemeRenderer | P04-T042 |
| THEME-020 | ThemeRenderer | P04-T042 |
| THEME-021 | ThemeRenderer | P04-T042 |
| THEME-022 | ThemeRenderer | P04-T042 |
| THEME-023 | ThemeRenderer | P04-T042 |
| THEME-024 | ThemeRenderer | P04-T042 |
| THEME-025 | ThemePreview | P04-T042 |
| THEME-026 | ThemeSettings | P04-T042 |
| THEME-027 | ThemeSettings | P04-T042 |
| THEME-028 | ThemeRenderer | P04-T042 |
| THEME-029 | ThemeSettings | P04-T042 |
| THEME-030 | ThemeEditor | P04-T042 |
| UI-004 | ThemeEditor | P04-T042 |
| THEME-031 | ThemeEditor | P04-T042 |
| THEME-032 | ThemeEditor | P04-T042 |
| THEME-033 | ThemeEditor | P04-T042 |
| THEME-034 | ThemeEditor | P04-T042 |
| THEME-035 | ThemeEditor | P04-T042 |
| THEME-036 | ThemeEditor | P04-T042 |
| UI-003 | ThemeEditor | P04-T042 |
| THEME-037 | ThemeEditor | P04-T042 |
| THEME-038 | ThemeEditor | P04-T042 |
| THEME-039 | ThemeEditor | P04-T042 |
| THEME-040 | ThemeEditor | P04-T042 |
| THEME-041 | ThemeEditor | P04-T042 |
| THEME-042 | ThemeEditor | P04-T042 |
| THEME-043 | ThemeEditor | P04-T042 |
| THEME-044 | ThemeStore | P04-T042 |
| THEME-045 | ThemeStore | P04-T042 |
| THEME-046 | ThemePackage | P04-T042 |
| THEME-047 | ThemePackage | P04-T042 |
| UI-034 | ThemeSettings | P04-T042 |
| THEME-048 | HeliBoard Themes | P01-T011 |
| UI-001 | HeliBoard Layout | P01-T011 |
| UI-002 | ThemeSettings | P04-T042 |
| SEC-009 | VoiceUI / PrivacyGate | P02-T021 |
| THEME-049 | VoiceUI | P02-T022 |
| THEME-050 | VoiceUI | P02-T022 |
| THEME-051 | VoiceUI | P02-T022 |
| THEME-052 | VoiceUI | P02-T022 |
| THEME-053 | VoiceSession | P02-T022 |
| THEME-054 | EditorBridge | P02-T022 |
| THEME-055 | VoiceSession | P02-T022 |
| THEME-056 | VoiceUI | P02-T022 |
| THEME-057 | VoiceSession / PrivacyGate | P02-T022 |
| THEME-058 | EditorBridge | P02-T022 |
| THEME-059 | ThemeRenderer / VoiceUI | P04-T042 |
| THEME-060 | ThemePackage | P04-T042 |
| THEME-061 | ThemeCatalog | P04-T042 |
| THEME-062 | ThemeRenderer / ResourceGovernor | P04-T042 |
| THEME-063 | ThemeRenderer | P04-T042 |
| THEME-064 | ResourceGovernor | P05-T053 |
| THEME-065 | ResourceGovernor | P05-T053 |
| THEME-066 | ResourceGovernor | P05-T053 |
| THEME-067 | ResourceGovernor | P05-T053 |
| THEME-068 | ResourceGovernor | P05-T053 |
| THEME-069 | ThemeRenderer | P04-T042 |
| THEME-070 | ThemePackage | P04-T042 |
| THEME-071 | ThemeCatalog | P04-T042 |
| THEME-072 | ThemePackage | P04-T042 |
| THEME-073 | ThemeCatalog / PrivacyGate | P04-T042 |
| THEME-074 | HeliBoard Layout / ThemeRenderer | P04-T042 |

- UI-010: Suggestions / Toolbar / P03-T034
- UI-011: Suggestions / Toolbar / P03-T034
- CLIP-026: ClipboardStore / UI / P04-T041
