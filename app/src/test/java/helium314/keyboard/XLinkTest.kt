package helium314.keyboard

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.utils.getKnownDictionariesForLocale
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class XLinkTest { // Without the X, SubtypeTests fail with ClassCastException. WTF?
    @Test fun knownDictionaries() {
        if (BuildConfig.BUILD_TYPE == "runTests") return // don't spam requests to Codeberg on every PR update
        val context = ApplicationProvider.getApplicationContext<App>()
        val urls = mutableSetOf<String>()
        context.assets.open("dictionaries_in_dict_repo.txt").reader().readLines().forEach { line ->
            if (line.isBlank()) return@forEach
            val localeId = if (line.startsWith("cldr,")) line.substringAfter(",")
                else line.substringAfter("_", "").substringBefore("__")
            assertTrue(localeId.isNotBlank(), "Dictionary entry missing a locale: $line")
            getKnownDictionariesForLocale(localeId.constructLocale(), context).forEach {
                urls.add(it.second)
            }
        }
        // Keep the upstream per-family link check; do not accidentally choose a missing family.
        val configuredFamilies = listOf("/dictionaries_experimental/", "/emoji_cldr_signal_dictionaries/", "/dictionaries/")
        val presentFamilies = configuredFamilies.filter { family -> urls.any { it.contains(family) } }
        assertTrue(presentFamilies.isNotEmpty(), "The dictionary catalog did not resolve to any URLs")
        val typeToCheck = presentFamilies.random()
        urls.forEach {
            if (it.contains(typeToCheck))
            checkLink(it)
        }
    }

    @Test fun dictionaryCatalogResolvesBuiltInCatalogFormats() {
        val context = ApplicationProvider.getApplicationContext<App>()
        val arabic = getKnownDictionariesForLocale("ar".constructLocale(), context).map { it.second }
        val turkish = getKnownDictionariesForLocale("tr".constructLocale(), context).map { it.second }
        assertTrue(arabic.any { it.endsWith("/emoji_ar.dict") })
        assertTrue(turkish.any { it.endsWith("/main_tr.dict") })
        assertTrue(turkish.any { it.endsWith("/main_tr__legacy.dict") })
    }

    @Test fun readmeLinks() {
        val file = File("../README.md")
        // Parse Markdown destinations, not filename-like substrings of prose.
        val links = Regex("""\[[^\]]+]\(([^\s)]+)\)""").findAll(file.readText()).map { it.groupValues[1] }
        for (link in links) {
            when {
                link.startsWith("https://") || link.startsWith("http://") -> checkLink(link)
                link.startsWith("#") -> Unit
                else -> assertTrue(File(file.parentFile, link.substringBefore('#')).exists(),
                    "Missing local README link: $link")
            }
        }
    }

    @Test fun layoutsLinks() {
        val file = File("../layouts.md")
        val linkRegex = "(?:https?:\\/\\/.)?(?:www\\.)?[-a-zA-Z0-9@%._\\+~#=]{2,256}\\.[a-z]{2,6}\\b(?:[-a-zA-Z0-9@:%_\\+.~#?&\\/\\/=]*)".toRegex()
        val links = linkRegex.findAll(file.readText())
        links.forEach {
            if (it.value.contains("heli", true))
                checkLink(it.value)
        }
    }

    @Test fun layoutsLinksInternal() {
        val file = File("../layouts.md")
        val internalLinkRegex = "app/src/\\b(?:[-a-zA-Z0-9@:%_\\+.~#?&\\/\\/=]*)".toRegex()
        val links = internalLinkRegex.findAll(file.readText())
        links.forEach {
            checkLink(it.value.replace("app/src", Links.GITHUB + "/blob/main/app/src"))
        }
    }

    @Test fun otherLinks() {
        listOf(Links.LICENSE, Links.LAYOUT_WIKI_URL, Links.WIKI_URL, Links.CUSTOM_LAYOUTS, Links.CUSTOM_COLORS).forEach {
            checkLink(it)
        }
    }

    private fun checkLink(link: String) {
        if (link.contains("wiki/"))
            return checkWikiLink(link)
        val url = URL(link)
        // Retry the same URL only. Never resample the dictionary family on gateway failure.
        val attempts = if (url.host == "codeberg.org" && url.path.endsWith(".dict")) 3 else 1
        var status = -1
        for (attempt in 1..attempts) {
            val connection = url.openConnection() as HttpURLConnection
            status = try {
                connection.requestMethod = "HEAD"
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.responseCode
            } finally {
                connection.disconnect()
            }
            if (attempt == attempts || status !in 502..504) break
            println("HTTP $status for $link, retrying same dictionary ($attempt)")
            Thread.sleep(1000L * attempt)
        }
        assertEquals(200, status, link)
    }

    private fun checkWikiLink(link: String) {
        val url = URL(link)
        val connection = url.openConnection() as HttpURLConnection
        if (connection.responseCode != 200)
            println("error checking $link")
        assertEquals(200, connection.responseCode)
        val text = connection.getInputStream().reader().readText()
        if ("Create new page" in text)
            println("error checking wiki $link")
        assert("Create new page" !in text)
    }
}
