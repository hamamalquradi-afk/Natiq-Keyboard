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

@RunWith(RobolectricTestRunner::class)
class XLinkTest { // Without the X, SubtypeTests fail with ClassCastException. WTF?
    @Test fun knownDictionaries() {
        if (BuildConfig.BUILD_TYPE == "runTests") return // don't spam requests to Codeberg on every PR update
        val context = ApplicationProvider.getApplicationContext<App>()
        val urls = mutableSetOf<String>()
        context.assets.open("dictionaries_in_dict_repo.txt").reader().readLines().forEach { line ->
            if (line.isBlank()) return@forEach
            // Match the two formats understood by the production dictionary catalog.
            val localeTag = when {
                line.startsWith("cldr,") -> line.substringAfter(',')
                '_' in line -> line.substringAfter('_').substringBefore("__")
                else -> error("Unrecognized dictionary catalog entry: $line")
            }
            check(localeTag.isNotBlank()) { "Dictionary entry has no locale: $line" }
            getKnownDictionariesForLocale(localeTag.constructLocale(), context).forEach {
                urls.add(it.second)
            }
        }
        // can't check everything at once, this will trigger some rate limit
        val typeToCheck = listOf("/dictionaries_experimental/", "/emoji_cldr_signal_dictionaries/", "/dictionaries/").random()
        urls.forEach {
            if (it.contains(typeToCheck))
            checkLink(it)
        }
    }

    @Test fun readmeLinks() {
        val repo = File("..")
        val readmes = listOf(File(repo, "README.md"), File(repo, "HeliBoard-README.md"))
        val external = """https?://[A-Za-z0-9@%._+~#=:/?&-]+""".toRegex()
        val relative = """\[[^\]]+]\((?!https?://|#)([^)\s]+)\)""".toRegex()
        val externalHeliLinks = linkedSetOf<String>()
        readmes.forEach { file ->
            val contents = file.readText()
            external.findAll(contents)
                .map { it.value.trimEnd('.') }
                .filter { it.contains("heli", ignoreCase = true) }
                .forEach { externalHeliLinks.add(it) }
            relative.findAll(contents).forEach {
                val path = it.groupValues[1].substringBefore('#').removePrefix("/")
                check(File(repo, path).isFile || File(repo, path).isDirectory) {
                    "Missing local link from " + file.name + ": " + path
                }
            }
        }
        check(externalHeliLinks.isNotEmpty()) { "No HeliBoard HTTPS links found in the README files" }
        externalHeliLinks.forEach { checkLink(it) }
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
        val connection = url.openConnection() as HttpURLConnection
        connection.requestMethod = "HEAD"
        if (connection.responseCode != 200)
            println("error checking $link")
        assertEquals(200, connection.responseCode)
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
