    // SPDX-License-Identifier: GPL-3.0-or-later
    // Offline PC experiment only. No account, no Spotify connection or native player.
    private enum class Preference { LOCAL, WIFI, ONLINE }
    private data class Net(val internet: Boolean = true, val wifi: Boolean = true,
        val metered: Boolean = false, val roaming: Boolean = false, val manual: Boolean = false)

    // isDownloaded is a routing input only in this test. Never change DownloadStore itself.
    private fun preferFile(option: Preference, n: Net): Boolean {
        if (n.manual || !n.internet) return true
        return when(option) {
            Preference.LOCAL -> true
            Preference.WIFI -> !n.wifi || n.metered || n.roaming
            Preference.ONLINE -> false
        }
    }

    private fun maskForRoute(useFile: (String) -> Boolean) {
        ReflectionHelpers.setField(link, "isDownloaded", useFile)
    }

    private fun playLocal() {
        choose()
        local.play()
        main.idle()
        local.onEvent("playing", tracks[1].uri, 1_000L)
        main.idle()
        assertTrue(local.isPlaying)
        ready()
    }

    @Test fun probe01_existingDownloadOnInitialSelection() {
        observeSoloist()
        maskForRoute { true }
        playLocal()
        assertFalse(link.wantsSoloist(tracks[1].uri))
        assertFalse(playbackDemand())
        assertSame(local, front)
        assertNull(ReflectionHelpers.getField<Any?>(service, "soloistTrial"))
    }

    @Test fun probe02_currentStreamThenADownload() {
        observeSoloist()
        maskForRoute { it == tracks[2].uri }
        playLocal()
        val r = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, r.uris[r.index])
        confirmTrack(tracks[1].uri)
        writeAudio()
        assertTrue(front is SoloistPlayer)
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        confirmTrack(tracks[2].uri)
        writeAudio()
        assertEquals(tracks[2].uri, front.currentMediaItem?.mediaId)
        assertFalse(link.wantsSoloist(tracks[2].uri))
        assertTrue("This test characterises the old behaviour, not the desired one", front is SoloistPlayer)
    }

    @Test fun probe03_wifiHandoverWaitsForSound() {
        observeSoloist()
        maskForRoute { preferFile(Preference.WIFI, Net()) }
        playLocal()
        assertTrue(playbackDemand())
        val r = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, r.uris[r.index])
        confirmTrack(tracks[1].uri)
        assertSame(local, front)
        assertEquals(0, pauses)
        writeAudio()
        assertTrue(front is SoloistPlayer)
        assertEquals(1, pauses)
        assertEquals(tracks[1].uri, front.currentMediaItem?.mediaId)
    }

    @Test fun probe04_silentTrialKeepsOriginalPlayer() {
        observeSoloist()
        maskForRoute { preferFile(Preference.WIFI, Net()) }
        playLocal()
        val r = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[1].uri, r.uris[r.index])
        main.idleFor(Duration.ofMillis(SoloistLink.HANDOVER_MS + 100))
        assertSame(local, front)
        assertTrue(local.isPlaying)
        assertEquals(0, pauses)
        assertEquals(tracks[1].uri, front.currentMediaItem?.mediaId)
    }

    @Test fun probe05_readyAloneDoesNotReturnToDiskOnMetering() {
        observeSoloist()
        var net = Net()
        maskForRoute { preferFile(Preference.WIFI, net) }
        playLocal()
        val r = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        confirmTrack(r.uris[r.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        net = Net(wifi = false, metered = true)
        ReflectionHelpers.getField<kotlinx.coroutines.channels.Channel<Unit>>(service, "soloistChanges").trySend(Unit)
        main.idle()
        assertFalse(link.wantsSoloist(tracks[1].uri))
        assertFalse(playbackDemand())
        assertTrue("Probe of an incomplete implementation", front is SoloistPlayer)
        ReflectionHelpers.getField<MutableStateFlow<Boolean>>(link, "_playsNow").value = false
        main.idleFor(Duration.ofMillis(200))
        assertSame(local, front)
        assertEquals(tracks[1].uri, front.currentMediaItem?.mediaId)
        assertEquals(tracks.map { it.uri }, (0 until front.mediaItemCount).map { front.getMediaItemAt(it).mediaId })
    }

    @Test fun probe06_onlyWifiDecisionHonoursHotspotsRoamingOfflineAndMobileChoices() {
        observeSoloist()
        ready()
        fun expect(option: Preference, n: Net, useSoloist: Boolean) {
            maskForRoute { preferFile(option, n) }
            assertEquals(useSoloist, link.wantsSoloist(tracks[1].uri))
            link.playbackDemand(tracks[1].uri)
            assertEquals(useSoloist, playbackDemand())
        }
        expect(Preference.WIFI, Net(), true)
        expect(Preference.WIFI, Net(metered = true), false)
        expect(Preference.WIFI, Net(roaming = true), false)
        expect(Preference.WIFI, Net(wifi = false), false)
        expect(Preference.ONLINE, Net(wifi = false, metered = true), true)
        expect(Preference.LOCAL, Net(), false)
        for (option in Preference.entries) {
            expect(option, Net(manual = true), false)
            expect(option, Net(internet = false), false)
        }
    }
    // Only the probe supplies this trigger. Call the actual service's swap on the
    // service scope, through the account lock, without losing global readiness.
    private fun enforceLocalForThisSelection(): Boolean {
        val uri = front.currentMediaItem?.mediaId ?: return false
        if (front !is SoloistPlayer || link.wantsSoloist(uri)) return false
        val swap = PlaybackService::class.java.declaredMethods.single { it.name == "swapPlayer" }
        swap.isAccessible = true
        val kind = swap.parameterTypes[0].enumConstants!!.single { (it as Enum<*>).name == "SPOTIFY" }
        val host = ReflectionHelpers.getField<CoroutineScope>(service, "scope")
        val completion = host.async<Any?> {
            kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn<Any?> { next ->
                swap.invoke(service, kind, true, next)
            }
        }
        pumpUntil { completion.isCompleted }
        main.idle()
        assertFalse(completion.isCancelled)
        return true
    }

    private fun loadWarmStream(saved: (String) -> Boolean) {
        observeSoloist()
        maskForRoute(saved)
        playLocal()
        val r = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        confirmTrack(r.uris[r.index])
        writeAudio()
        assertTrue(front is SoloistPlayer)
        assertTrue(front.playWhenReady)
        assertEquals(tracks[1].uri, front.currentMediaItem?.mediaId)
    }

    private fun reportPlace(index: Int, at: Long, playing: Boolean) {
        val events = ReflectionHelpers.getField<MutableSharedFlow<SoloistEvent>>(link.soloist.engine, "_events")
        assertTrue(events.tryEmit(SoloistEvent.PlaybackState(
            if (playing) "playing" else "paused",
            SoloistEntity(tracks[index].uri, "track", "Song", 60_000, null, emptyList(), null),
            null, dev.lelonio.square.playback.soloist.SoloistPosition(at, System.currentTimeMillis(), if (playing) 1.0 else 0.0),
            null, true, null,
        )))
        main.idle()
    }

    private fun checkRestored(index: Int, min: Long, playing: Boolean) {
        assertEquals(tracks[index].uri, front.currentMediaItem?.mediaId)
        val before = front.currentPosition
        assertTrue("The observed position should be near the simulated one: $before vs $min", before in min - 500 .. min + 500)
        val order = (0 until front.mediaItemCount).map { front.getMediaItemAt(it).mediaId }
        assertEquals(tracks.map { it.uri }, order)
        assertTrue(enforceLocalForThisSelection())
        assertSame(local, front)
        assertTrue(link.playsNow.value)
        assertEquals(tracks[index].uri, local.currentMediaItem?.mediaId)
        assertEquals(index, local.currentMediaItemIndex)
        assertEquals(order, (0 until local.mediaItemCount).map { local.getMediaItemAt(it).mediaId })
        assertEquals(playing, local.isLocalPlaybackRequested)
        assertTrue("Unexpected handover position ${local.currentPosition} for $before", local.currentPosition in before - 500 .. before + 500)
        assertFalse(enforceLocalForThisSelection())
        assertNull(requests.poll())
    }

    @Test fun probe07_postSelectionReturnAlreadyIssuedOnePlay() {
        loadWarmStream { it == tracks[2].uri }
        sessionPlayer.seekToNextMediaItem()
        main.idle()
        // Characterise the failed zero-command criterion before any simulated
        // reply or handback. The late strategy is expected to violate the zero-command goal.
        val next = checkNotNull(requests.poll(5, TimeUnit.SECONDS))
        assertEquals(tracks[2].uri, next.uris[next.index])
        assertEquals(0L, next.positionMs)
        reportPlace(2, 4_000L, true)
        writeAudio()
        checkRestored(2, 4_000L, true)
    }

    @Test fun probe08_enforcedReturnOnNetworkChange() {
        var net = Net()
        loadWarmStream { preferFile(Preference.WIFI, net) }
        reportPlace(1, 21_500L, true)
        net = Net(metered = true, wifi = false)
        checkRestored(1, 21_500L, true)
    }

    @Test fun probe09_pauseBeforeNetworkChangeStaysPaused() {
        var net = Net()
        loadWarmStream { preferFile(Preference.WIFI, net) }
        sessionPlayer.pause()
        main.idle()
        reportPlace(1, 23_000L, false)
        assertFalse(front.playWhenReady)
        net = Net(metered = true)
        checkRestored(1, 23_000L, false)
    }

    @Test fun probe10_enforcedReturnOnAutoadvance() {
        loadWarmStream { it == tracks[2].uri }
        reportPlace(2, 3_000L, true)
        writeAudio()
        checkRestored(2, 3_000L, true)
    }

    @Test fun probe11_chooseDownloadedTargetBeforeSendingNext() {
        loadWarmStream { it == tracks[2].uri }
        val index = sessionPlayer.nextMediaItemIndex
        val order = (0 until sessionPlayer.mediaItemCount).map { sessionPlayer.getMediaItemAt(it) }
        assertEquals(2, index)
        val target = order[index].mediaId
        assertEquals(tracks[2].uri, target)
        assertFalse(link.wantsSoloist(target))
        val host = ReflectionHelpers.getField<CoroutineScope>(service, "scope")
        handback.clear()
        val completion = host.async {
            service.ensurePlayerFor(target)
            sessionPlayer.setMediaItems(order, index, 0)
            sessionPlayer.play()
        }
        pumpUntil { completion.isCompleted }
        assertFalse(completion.isCancelled)
        main.idleFor(Duration.ofMillis(200))
        assertSame(local, front)
        assertTrue(local.isLocalPlaybackRequested)
        assertEquals(target, local.currentMediaItem?.mediaId)
        assertEquals(index, local.currentMediaItemIndex)
        assertEquals(0L, local.currentPosition)
        assertEquals(tracks.map { it.uri }, (0 until local.mediaItemCount).map { local.getMediaItemAt(it).mediaId })
        assertNull(requests.poll(250, TimeUnit.MILLISECONDS))
        assertEquals(listOf("load 2 true 0"), handback)
    }
