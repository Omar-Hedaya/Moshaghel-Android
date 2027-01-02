package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import org.junit.Assert.assertEquals
import org.junit.Test

class WifiRemoteServerTest {

    @Test
    fun routesUploadedFilesToMatchingMoshaghelFolders() {
        assertEquals(MoshaghelFolder.SUBTITLES, WifiRemoteServer.resolveUploadFolder("lec1.srt"))
        assertEquals(MoshaghelFolder.AUDIO, WifiRemoteServer.resolveUploadFolder("note.mp3"))
        assertEquals(MoshaghelFolder.SCREENSHOTS, WifiRemoteServer.resolveUploadFolder("slide.png"))
        assertEquals(MoshaghelFolder.RECORDINGS, WifiRemoteServer.resolveUploadFolder("demo.mp4"))
        assertEquals(MoshaghelFolder.DOCUMENTS, WifiRemoteServer.resolveUploadFolder("notes.pdf"))
    }
}
