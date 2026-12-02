# خريطة القدرات: ما استفدناه من التطبيقات المرجعية وأين يعمل في MediaHub

نطاق الفحص (بصراحة): فُحصت حزمة VLC 3.7.0 وKodi 16.1 وM3U IPTV 2.2.0 فحصاً ساكناً (الـ Manifest والمكتبات والنصوص). لا يوجد فك ترجمة للكود، ولم يُنسخ منها كود. ‏Kodi مرخّص GPLv2، وتطبيق M3U IPTV يعمل على أندرويد 5 فأعلى (minAPI21) فلا يشتغل على API 18. لم تُرفع حزمة RetroArch ولا عارض صور مستقل، فخذ بند الريموت من سلوك VLC وKodi.

| القدرة | ما تعلمناه | أين في MediaHub | يعمل بالاختبار |
|---|---|---|---|
| قراءة الملفات المحلية | VLC يجمع الوحدات من 3 مصادر: قائمة النظام، `/proc/mounts`، والمجلدات المعتادة | `VolumeScanner`, `MountParser`, `MainActivity` (قراءة في خيط خلفي) | `MountParserTest` |
| تشغيل الفيديو والروابط | VLC يحدد `--vout/--aout` ويفتح كل ملف بخيار ترميز صريح | `PlayerActivity` + إعدادات مخرج الصورة والصوت + تبديل تلقائي إلى SW | ترجمة + `PlaybackFlowTest` |
| قوائم M3U/M3U8/PLS | تطبيقات IPTV: ترويسة `#EXTM3U`، مدة عشرية في `#EXTINF`، `group-title`، `#EXTGRP`، `#EXTVLCOPT` (user-agent وreferrer) | `M3uPlaylistParser` (مجموعات وخيارات HTTP لكل قناة) | `M3uParserTest`, `ReferenceLessonsTest` |
| تنظيم القنوات | بحث بالاسم والمجموعة في قائمة طويلة | نافذة القنوات في `PlayerActivity` (حقل بحث، 5000 قناة) | ترجمة |
| استئناف المشاهدة | Kodi يخزّن نقطة استئناف لكل ملف ويكمل منها | `ResumeLogic`, `ResumeStore` + إعداد «استئناف المشاهدة» | `ReferenceLessonsTest` |
| عرض الصور | Kodi: عرض شرائح من المجلد. ذاكرة API 18 قليلة | `ImageActivity`: محلي وويب و`content://`، RGB_565، إعادة المحاولة عند نفاد الذاكرة، EXIF، عرض شرائح بـ OK | `ReferenceLessonsTest` (الحجم) |
| الريموت | OK للإيقاف/التشغيل، يمين/يسار للتقديم، أعلى/أسفل للتنقل، MENU للإعدادات | `PlayerActivity.onKeyDown`, `ImageActivity.onKeyDown`, `MainActivity.onKeyUp` | مراجعة يدوية |
| حفظ الإعدادات | إعدادات بقيم محددة سلفاً لا تُخطئ | `SettingsModel` / `Prefs` / `SettingsActivity` (قيمة تالفة ترجع للافتراضي) | `SettingsModelTest` |
| التحديث عبر GitHub Releases | مفتاح توقيع ثابت، وملف APK واحد في كل Release | `UpdateChecker`, `UpdateHelper`, `Net`, `TrustBundle`, `.github/workflows/main.yml` | `UpdateCheckerTest`, `TrustBundleTest` |
| الأعطال | تقرير يُعرض في التشغيل التالي | `CrashLog` | `CrashLogTest` |

ما لا يغطيه الاختبار الآلي: التشغيل الفعلي على الصندوق (فك الترميز ومخارج الصورة)، وسلوك الريموت، والتثبيت من GitHub.
