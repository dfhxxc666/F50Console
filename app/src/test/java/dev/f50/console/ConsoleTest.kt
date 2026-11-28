package dev.f50.console

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class ConsoleTest {
    @Test fun greetingStaysInTfFileRoutes() {
        assertTrue(isTfFilesPath("/F50"))
        assertTrue(isTfFilesPath("/F50/测试"))
        assertFalse(isTfFilesPath("/F50-alt"))
        assertFalse(isTfFilesPath("/@login"))
    }

    private val header = "time\tprotocol\tdestination\tport\tfailure\trule\troute"

    @Test fun panelRootsAndManagementPath() {
        assertEquals("http://192.168.77.1:9090/ui/metacubexd/", Entry.META.url)
        assertEquals("http://192.168.77.1:9090/ui/zashboard/", Entry.ZASH.url)
        assertEquals("http://192.168.77.1:5244/@manage", Entry.FILE_ADMIN.url)
        assertEquals("http://192.168.77.1/cgi-bin/luci/admin/services/openclash", Entry.CLASH.url)
        assertEquals("http://192.168.0.1:2333/", Entry.TOOLS.url)
    }

    @Test fun onlyProxyDashboardsOfferBrowserShortcutOnHome() {
        assertEquals(setOf(Entry.ZASH, Entry.META), Entry.entries.filter { it.supportsExternalBrowser }.toSet())
    }

    @Test fun serviceRequiresExactOrigin() {
        assertTrue(Service.FILES.accepts(Entry.FILE_ADMIN.url))
        assertFalse(Service.FILES.accepts(Entry.META.url))
        assertFalse(Service.FILES.accepts("http://192.168.77.1:5244@other.example/@manage"))
        assertFalse(Service.FILES.accepts("http://user@192.168.77.1:5244/@manage"))
        assertFalse(Service.FILES.accepts("https://192.168.77.1:5244/@manage"))
    }

    @Test fun panelSetupRoutesKeepTheirOwnBasePaths() {
        val metaSetup = if (EXPERIMENTAL_GLASS) Entry.META.url else "${Entry.META.url}#/setup"
        assertEquals(metaSetup, Entry.META.panelSetupUrl)
        assertEquals("http://192.168.77.1:9090/ui/zashboard/#/setup", Entry.ZASH.panelSetupUrl)
        assertNull(Entry.FILE_ADMIN.panelSetupUrl)
    }

    @Test fun logsKeepRetriesAndSkipIncompleteRows() {
        val older = "2026-11-26T20:00:00+08:00\ttcp\ta.test\t443\ttimeout\tRULE\tDIRECT"
        val newer = "2026-11-26T20:05:00+08:00\tudp\tb.test\t53\tdns\tMATCH\t"
        val parsed = parseFaults("\uFEFF$header\r\n$newer\r\n$older\r\n$older\r\npartial".replace("\\uFEFF", "\uFEFF"))
        assertEquals(listOf("b.test", "a.test", "a.test"), parsed.map(Fault::destination))
        assertEquals("", parsed.first().route)
        assertTrue(parseFaults(header).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonLogResponse() {
        parseFaults("<html>OpenList login</html>")
    }

    @Test fun restrictsLogDownloadsToWebDavFile() {
        assertTrue(validLogUrl("http://192.168.77.1:5244/dav/logs/events.tsv"))
        assertFalse(validLogUrl("http://192.168.77.1:5244/dav/logs/%2e%2e/events.tsv"))
        assertFalse(validLogUrl("http://192.168.77.1:5244/@manage/events.tsv"))
        assertFalse(validLogUrl("http://192.168.77.1:5244/dav/logs/events.tsv?credential"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundedReadRejectsOversizedInput() {
        ByteArrayInputStream(ByteArray(9)).readBounded(8)
    }
}
