package com.tx24.spicyplayer.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every way the connection can stand, for the tests that go through them all. */
internal val ALL_LINKS = listOf(
    RemoteLink.NotSetUp,
    RemoteLink.Waiting,
    RemoteLink.Declined,
    RemoteLink.Failed(SignInFailure.Unfinished),
    RemoteLink.Failed(SignInFailure.Offline),
    RemoteLink.Failed(SignInFailure.NoBrowser),
    RemoteLink.Connected(null, "", "", playing = false, checking = true),
    RemoteLink.Connected(null, "", "", playing = false),
    RemoteLink.Connected("High and Dry", "Radiohead", "MacBook Pro", playing = true),
    RemoteLink.Connected("High and Dry", "Radiohead", "MacBook Pro", playing = false),
    RemoteLink.Expired,
    RemoteLink.Offline,
    RemoteLink.Paused(0),
    RemoteLink.Refused,
    RemoteLink.BadClient,
)

class LinkStatusTest {
    private val clock: (Long) -> String = { "16:40" }

    @Test fun everythingButNotSetUpIsExplained() {
        assertNull(RemoteLink.NotSetUp.status(clock))
        (ALL_LINKS - RemoteLink.NotSetUp).forEach { link ->
            val status = link.status(clock)
            assertNotNull(link.toString(), status)
            assertTrue("$link: a short title", status!!.title.length <= 40)
            assertTrue("$link: a full sentence or the song", status.description.length > 15)
        }
    }

    @Test fun namesTheDeviceAndTheSong() {
        val playing = RemoteLink.Connected("Song", "Artist", "Kitchen", playing = true)
        assertEquals("Following Kitchen", playing.status(clock)?.title)
        assertEquals("Spotify Connect · Song by Artist", playing.status(clock)?.description)
        assertEquals("Paused on Kitchen", playing.copy(playing = false).status(clock)?.title)
        assertEquals("Connected", playing.copy(device = "").status(clock)?.title)
        assertEquals("Spotify Connect · Song", playing.copy(artist = "").status(clock)?.description)
    }

    @Test fun saysWhenItGoesOn() {
        assertEquals("Paused until 16:40", RemoteLink.Paused(1).status(clock)?.title)
        assertEquals(true, RemoteLink.Paused(1).idleHint(clock)?.endsWith("again at 16:40."))
    }

    @Test fun theLyricsScreenExplainsOnlyWhatKeepsItEmpty() {
        val silent = ALL_LINKS.filter { it.idleHint(clock) == null }
        assertEquals(
            listOf(
                RemoteLink.NotSetUp, RemoteLink.Waiting, RemoteLink.Declined,
                RemoteLink.Failed(SignInFailure.Unfinished), RemoteLink.Failed(SignInFailure.Offline), RemoteLink.Failed(SignInFailure.NoBrowser),
                RemoteLink.Connected(null, "", "", playing = false, checking = true),
                RemoteLink.Connected(null, "", "", playing = false),
                RemoteLink.Connected("High and Dry", "Radiohead", "MacBook Pro", playing = true),
                RemoteLink.Connected("High and Dry", "Radiohead", "MacBook Pro", playing = false),
            ),
            silent,
        )
    }

    @Test fun problemsToFixPointToSettings() = listOf(RemoteLink.Expired, RemoteLink.Refused, RemoteLink.BadClient).forEach {
        assertTrue(it.toString(), "Settings › Advanced" in it.idleHint(clock)!!)
    }
}
