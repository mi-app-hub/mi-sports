package com.jlees.misports

import com.jlees.misports.data.Downloads
import com.jlees.misports.data.Settings
import com.jlees.misports.data.json
import org.junit.Assert.*
import org.junit.Test

/** Settings › Downloads: every automatic download has a switch, on as before for settings saved by older versions. */
class DownloadsTest {
    @Test fun olderSettingsKeepEveryDownloadOn() {
        val s = json.decodeFromString(Settings.serializer(), """{"showOdds":false,"backgroundUpdates":true}""")
        assertTrue(s.autoRefresh && s.downloadImages && s.tournamentLists && s.updateChecks)
    }

    @Test fun theSwitchesWorkOutsideTheScreensFollowTheSettings() {
        Downloads.follow(Settings(autoRefresh = false, downloadImages = false))
        assertFalse(Downloads.autoRefresh || Downloads.images)
        Downloads.follow(Settings())
        assertTrue(Downloads.autoRefresh && Downloads.images)
    }
}
