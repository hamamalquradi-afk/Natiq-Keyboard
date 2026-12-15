# 1.0.2 acceptance ledger

The submitted contract supplies a range and grouped requirements without individual ID definitions. This is a provisional crosswalk in workstream order. It does not claim to reconstruct a missing owner registry. File names refer to the unique components under app/src or docs unless paths are given.

Device means code present with physical acceptance outstanding. Partial denotes retained functionality or incomplete visual scope. Pending requires CI or owner evidence. Blocked follows the licensing decision. Run evidence belongs to the actual CI commit.

| ID | Scope | Source | Verification | Acceptance |
|---|---|---|---|---|
| NAT-001 | Launcher identity | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-002 | Welcome | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-003 | Active IME status | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-004 | System activation and selection | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-005 | Theme snapshot | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-006 | Typing sandbox | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-007 | Quick access | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-008 | First run | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-009 | Retain existing installation | Product.kt, SettingsActivity.kt | Launch on fresh and upgraded devices | device |
| NAT-010 | Home route | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-011 | Themes route | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-012 | Settings route | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-013 | Deep settings | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-014 | Back stack | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-015 | System appearance | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-016 | Light and dark | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-017 | AMOLED | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-018 | Dynamic palette | SettingsNavHost.kt, Theme.kt | Navigate both directions, rotate and switch modes | device |
| NAT-019 | Settings groups | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-020 | Summary text | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-021 | Bilingual search | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-022 | Synonyms | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-023 | No matches | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-024 | Search controls | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-025 | Settings hierarchy | SettingsContainer.kt, SearchScreen.kt, MainSettingsScreen.kt | Search both languages, inspect detail and back | partial |
| NAT-026 | Height | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-027 | Side padding | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-028 | Bottom height and padding | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-029 | Gaps | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-030 | Fonts and hints | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-031 | Split spacing | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-032 | Live sketch | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-033 | Revert and defaults | KeyboardScalePreference.kt, AppearanceScreen.kt | Compare sketch and IME in both orientations | partial |
| NAT-034 | Ctrl placement | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-035 | Symbol transition | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-036 | Language | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-037 | Space | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-038 | Punctuation | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-039 | Action keys | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-040 | Ctrl actions | KeyboardParser.kt, NatiqClipboardImeTest.kt | IME instrumentation and physical narrow screen | device |
| NAT-041 | Ordering | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-042 | Pinning and clipboard tools | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-043 | Captions | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-044 | Drag | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-045 | Accessible moves | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-046 | Tool summary | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-047 | Overflow | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-048 | Refresh | ToolbarScreen.kt, ToolbarUtils.kt, ReorderDialog.kt, SuggestionStripView.kt | Toolbar preferences JVM and IME interaction | device |
| NAT-049 | ML Kit distribution | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-050 | Language picker and swap | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-051 | Source buffer | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-052 | Translation insertion | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-053 | Stale responses | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-054 | Model downloads | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-055 | Offline translation | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-056 | Sensitive inputs | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-057 | Model deletion | TRANSLATION.md, Product.kt | License and API review only | blocked |
| NAT-058 | Consent | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-059 | Start and stop | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-060 | Level meter | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-061 | Language | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-062 | Status | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-063 | Editor safety | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-064 | Voice continuity | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-065 | Typing preservation | NatiqVoice.kt, SuggestionStripView.kt, LatinIME.java | Provider and real editor checks | device |
| NAT-066 | Sections | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-067 | Photo and personal entry | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-068 | Category navigation | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-069 | Search | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-070 | Static and motion | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-071 | Favorites | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-072 | Downloads | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-073 | More | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-074 | Localized sample | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-075 | Test field | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-076 | Original 500 | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-077 | Append-only feed | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-078 | Integrity | NatiqGallery.kt, NatiqIndex.kt, NatiqArchivePlatformTest.kt | Catalog instrumentation and manual browsing | device |
| NAT-079 | Ten plates | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-080 | Animation lifecycle | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-081 | Personal editor | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-082 | Fit and crop | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-083 | Opacity | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-084 | Color | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-085 | Font | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-086 | Radius | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-087 | Outline | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-088 | Function palette | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-089 | Highlight | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-090 | Theme export | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-091 | Legacy defaults | StudioCollection.kt, NatiqArt.kt, KeyboardView.java, NatiqGallery.kt | Render digests, exchange and inspect device | device |
| NAT-092 | Popup styles | KeyPreviewView.java, EmojiSearchActivity.kt, NatiqClipboardPreference.kt | IME tests and TalkBack | partial |
| NAT-093 | Emoji results and favorites | KeyPreviewView.java, EmojiSearchActivity.kt, NatiqClipboardPreference.kt | IME tests and TalkBack | partial |
| NAT-094 | Clipboard appearance | KeyPreviewView.java, EmojiSearchActivity.kt, NatiqClipboardPreference.kt | IME tests and TalkBack | partial |
| NAT-095 | RTL | KeyPreviewView.java, EmojiSearchActivity.kt, NatiqClipboardPreference.kt | IME tests and TalkBack | partial |
| NAT-096 | Accessibility | KeyPreviewView.java, EmojiSearchActivity.kt, NatiqClipboardPreference.kt | IME tests and TalkBack | partial |
| NAT-097 | About | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-098 | Bilingual biography | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-099 | Email | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-100 | Dialer | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-101 | Developer GitHub | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-102 | Source and credits | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-103 | Issue report | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-104 | Sharing | Product.kt, AboutScreen.kt, natiq_product.xml, Constants.kt | Resource tests, open links on device | device |
| NAT-105 | Archive safety | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-106 | Upgrade identity | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-107 | Release metadata | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-108 | Signing lineage | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-109 | Regression matrix | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-110 | Performance | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-111 | Privacy and Play readiness | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |
| NAT-112 | Documentation | NatiqArchive.kt, build.gradle.kts, tools/natiq-release, docs | CI XML and APK checks, then physical upgrade | pending |

## Removal and review ledger

ToolbarUtils replaced an unscoped worker touching views with a delayed view callback. AboutScreen moved ordinary project links to official destinations and left diagnostics accessible via settings search. NatiqIndex removed the explicit 1500-row limit while preserving a byte limit. No JNI, database schema, encryption alias, speech engine, upstream license, test or application dependency removed. The app palette does not edit keyboard colors. No paid SDK or new application dependency.

The launch gallery and home preview use approximate samples. Category updates remain limited by feed size and thumbnail availability. No new translation backend, independent popup shape separate from key shape, independently verified Play review, device battery profile or real upgrade result. Existing toolbar summary and dimension sketch need accessibility and physical checks. No general performance claim.
