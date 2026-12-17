// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.playback.soloist

import java.util.Locale

/**
 * The words Soloist's text may keep when it leaves the phone (re-check of
 * 14/12, NEON-2): the log copied from the page, «Report a problem», the last
 * error. Twice a list of what to hide missed a case; so the last pass of
 * [SoloistScrub] keeps only what is known to be safe, and hides everything
 * else ([SoloistScrub.known]).
 *
 * Known is: a word of this list, in any case, with the endings English adds
 * (-s, -es, -ed, -ing, -er, -ly), two of them written as one (devicename), a
 * camelCase run of them (addUser, AudioTrackCallback), one of them followed by
 * a short number (login5, ipv4, arm64), a single letter. The list is the vocabulary of the messages, not
 * of what they are about: the words of Soloist's lines seen so far, of
 * curl, of the C library's errors, of Java's and OkHttp's exceptions, of the
 * launcher and of the guard (SoloistScrubTest checks that every line of these
 * two stays whole), of the log's own fixed labels. No first names, no places,
 * no titles on purpose; but a name may still be made only of these words
 * («Living Room», «Shape of You», «Let It Be», «Max Walker's speaker»). What
 * Soloist names, it puts in quotes, and [SoloistScrub] hides the text in
 * quotes before this list is read (final touches of 14/12); a name without
 * quotes made only of these words stays.
 *
 * A word missing here costs a «[hidden]» in a line, not a leak: add it when a
 * log shows it is needed.
 */
internal object SoloistWords {

    private val words: Set<String> = buildSet {
        listOf(
            // ---- English that holds a message together
            """
            a an the this that these those it its it's there here what which when where why how who whom
            and or nor but not no yes if then else than so as also too very only just even still yet already
            again ever never always often once twice now soon later before after during while until since
            to of in on at by for from with without within into onto over under above below between through
            across along around about against among per via vs off out up down back away
            is are was were be been being am do does did done doing has have had having can could cannot
            couldn would should will shall may might must need needs needed isn aren wasn weren doesn didn don
            won hasn haven hadn shouldn wouldn mustn let lets
            i we you they me us them my our your their mine ours yours one ones some any all none each every
            both either neither more most less least many much few several other others another such same own
            new old first last next previous prev current default
            zero two three four five six seven eight nine ten hundred thousand
            ok okay true false null nil none undefined unknown empty
            get gets got gotten set sets put use used uses using make makes made give gives gave given take takes
            took taken keep keeps kept see sees saw seen try tries tried tell told ask asked say says said
            find finds found lose lost reach reached leave left come came go goes went gone
            """,
            // ---- what a program says happened
            """
            start started starting starts stop stopped stopping stops run running ran runs rerun
            open opened opening opens close closed closing closes shutdown shut
            connect connected connecting connects connection connections connector disconnect disconnected
            reconnect reconnected reconnecting reconnection
            retry retrying retries retried attempt attempts tries
            fail failed failing fails failure failures error errors err warn warning warnings warned
            info debug trace verbose fatal panic crash crashed crashes abort aborted abort exception exceptions
            exit exited exiting exits quit kill killed signal signals signaled interrupted interrupt
            receive received receiving recv send sent sending read reading reads write writing wrote written writes
            load loaded loading save saved saving init initialization initialize initialized initializing initialise initialised
            create created creating delete deleted deleting remove removed removing add added adding
            update updated updating upgrade register registered registering unregister unregistered
            resolve resolved resolving resolver request requested requesting requests response responses
            respond responded reply replied answer answered
            timeout timeouts timed time times wait waiting waited waits expect expected unexpected unexpectedly
            allow allowed allows deny denied refuse refused refusing reject rejected accept accepted accepting
            block blocked blocking check checked checking verify verified verification
            parse parsed parsing parser decode decoded decoding decoder encode encoded encoding encoder
            handle handled handling handler handlers process processed processing processes
            finish finished complete completed completion ready done begin began end ended ending
            skip skipped skipping ignore ignored cancel cancelled canceled cancelling
            change changed changing switch switched select selected choose chose chosen
            play played playing plays pause paused pausing resume resumed seek seeking seeked
            fetch fetched fetching download downloaded downloading install installed installing
            restore restored renew renewal renewed offer offered report reported reporting
            announce announced announcement advertise advertised pair paired pairing
            sign signed signing login logged logging logout log logs
            bind bound binding listen listening listens listener listeners
            map mapped mapping unmapped mount mounted attach attached detach detached
            mix mixed mixing drop dropped dropping flush flushed sync synced push pushed pull pulled
            lookup looked look apply applied enable enabled disable disabled
            transfer transferred transferring follow followed release released acquire acquired lock locked unlock
            spawn spawned exec executed execute fork forked clone join joined
            copy copied move moved rename renamed replace replaced call called calls return returned returns
            give took throw thrown threw catch caught raise raised
            support supported supports unsupported require required requires
            occur occurred happen happened
            """,
            // ---- things a program talks about
            """
            address addresses addr host hostname hosts server servers client clients peer peers port ports
            socket sockets network networks net internet wifi cellular mobile data dns http https tcp udp tls ssl
            url urls uri path paths file files filename directory folder dir dirs home tmp temp cache cached
            config configuration settings setting prefs preferences option options argument arguments arg args
            parameter parameters param params value values field fields key keys name names id ids identifier
            type types kind mode modes state states status code codes message messages msg reason result results
            header headers body content payload length size count number total limit limits max min maximum
            minimum average avg rate rates level levels time timer timestamp date day days hour hours minute
            minutes second seconds millisecond milliseconds interval delay deadline period window
            round step phase stage thread threads pid task tasks job jobs queue queued event events callback
            service services module modules library libraries lib symbol symbols function method class object
            instance memory heap stack pointer buffer buffers frame frames chunk chunks block blocks page pages
            range offset position index entry entries item items list array table record records row column
            line lines word words text string strings char character characters byte bytes bit bits
            format formats version versions build builds release update updates patch platform arch abi cpu
            core cores battery power wake mutex semaphore future promise
            hash digest checksum signature certificate certificates cert certs trust chain issuer
            permission permissions access security secure insecure sandbox policy policies rule rules
            account accounts user users session sessions profile credentials credential token tokens auth
            authentication authorization authorized unauthorized oauth bearer basic secret secrets password
            cookie cookies blob login username
            device devices phone phones smartphone tablet computer speaker speakers tv avr stb dongle console
            automobile smartwatch chromebook watch android linux app apps application applications system
            os kernel shell
            error errno exception problem issue fault bug crash cause
            input output source destination target sink sinks
            """,
            // ---- describing it
            """
            good bad wrong right correct incorrect valid invalid full partial whole half incomplete
            available unavailable possible impossible able unable known unknown missing present absent
            active inactive online offline alive dead busy free idle high low long short slow fast big small
            large tiny huge little better worse best worst temporary permanent permanently temporarily
            local remote public private internal external global main primary secondary single multiple
            unique duplicate different similar same pending final initial raw real virtual native static
            dynamic manual automatic auto ready empty broken stale fresh late early
            closed open readonly writable readable executable
            successfully success successful unsuccessful
            """,
            // ---- curl, OpenSSL, the C library's errors and their names
            """
            curl libcurl easy multi proxy redirect redirects redirected weird partial transferred
            peer reset unreachable refused abort aborted aborting reached
            operation operations permitted such interrupted illegal seek pipe broken
            argument list exec too long temporarily resource resources deadlock avoided descriptor descriptors
            device inappropriate ioctl quota exceeded
            numerical domain range result results identifier removed
            already progress stream streams streaming streamed
            transport endpoint shutdown family protocol protocols destination wrong
            route routes routing link links symbolic levels message
            space left disk storage limit cross
            name names table overflow underflow overrun underrun
            econnrefused econnreset econnaborted etimedout enetunreach ehostunreach enotconn enotsock eaddrinuse
            eaddrnotavail eafnosupport eprotonosupport eopnotsupp enosys einprogress ealready ewouldblock eagain
            eintr eio enoent esrch enxio e2big enoexec ebadf echild enomem eacces efault ebusy eexist exdev enodev
            enotdir eisdir einval enfile emfile enotty efbig enospc espipe erofs emlink epipe edom erange
            eperm enobufs eisconn eshutdown ehostdown enetdown enetreset eproto emsgsize enametoolong enotempty
            eloop enodata etime eoverflow eilseq ecanceled enotsup eprototype enoprotoopt esocktnosupport
            sigsegv sigabrt sigbus sigill sigfpe sigkill sigterm sigpipe sigsys sigint sighup sigchld sigusr
            sigtrap sigalrm sigstop sigcont
            openssl boringssl handshake handshakes cipher ciphers verify certificate expired revoked unknown
            alert ca crl ocsp sni alpn x509 pem der rsa ecdsa sha md5 crc aes gcm cbc hmac
            """,
            // ---- Java, Android, OkHttp
            """
            java javax kotlin kotlinx okhttp okhttp3 okio android androidx io nio lang util concurrent
            jni jvm art dalvik binder looper ui
            canceled cancelled closed reset abort pipe socket stream expected but was response protocol
            upgrade websocket websockets handshake ping pong frame frames
            failed connect timed out timeout read write
            nsd nsdmanager mdns dnssd bonjour avahi multicast broadcast unicast discovery discover discovered
            resolve resolved resolution
            """,
            // ---- Spotify, Connect, Soloist
            """
            spotify soloist zeroconf zc connect spirc dealer ap accesspoint apresolve spclient login5 keymaster
            gaia hermes mercury cdn audio audiokey playplay widevine drm license licenses
            track tracks episode episodes playlist playlists album albums artist artists show shows
            context contexts queue queued player players playback playing paused buffering buffer idle
            volume shuffle repeat seek skip next prev previous transfer cluster
            adduser getinfo resetusers action status statusstring spotifyerror version deviceid devicetype
            remotename publickey brand branddisplayname model modeldisplayname libraryversion resolverversion
            groupstatus voicesupport activeuser productid availability scope scopes supported capabilities
            accountreq tokentype premium free family duo student
            codec codecs flac ogg vorbis mp3 aac opus mp4 pcm wav alac bitrate kbps quality lossless lossy
            normalization normalize normalise loudness gain lufs crossfade gapless automix transition
            transitions speech dj sample samples rate channels channel mono stereo latency underrun underruns
            pulse pulseaudio pa alsa aaudio opensles audiotrack track mixer resampler resample resampled
            dac hz khz mhz db ms us ns kb mb gb kib mib gib bps mbps
            fifo pipe pcm s16le s24le s32le f32le s16 s24 s32 f32 float float32 int16 int24 int32
            web app desktop mobile
            fluidify square guard guards launcher launch launches launched sandbox seccomp syscall syscalls
            crashpad handler epoll ipv ipv4 ipv6 inet unix loopback marker len dup dup3 memfd elf bss
            segment segments loader confinement lifetime room fixed taken moved matched unmatched
            option opt child children self where any other short gone kept
            glibc libc ld bionic linker dlopen dlsym dlerror symbol relocation relocations
            aarch64 arm64 armeabi arm x86 x64 amd64 i386
            leftover leftovers stray strays withdrawal advertised announcement
            sign signin seen same mismatch confirmed confirm reached reach
            """,
            // ---- the general words of software, as messages use them
            """
            accept act action actions activity actual adjust admin advance agent ahead alert align allocate
            allocated allocation alone alter alternate although amount analyze anchor anyway apart api apis
            appropriate approve approved area arrive arrived artifact assert assertion assign assigned assume
            async asynchronous attribute attributes author avoid await awaiting aware
            background backend backoff backup balance band bandwidth bar base based batch because become
            behavior behaviour behind beside beta beyond binary blank board boot bottom boundary box branch
            break bridge brief bring built bundle burst button
            calculate calculated calculator capability capacity capture card care carry case cast category
            center centre certain choice circle claim clean cleaned cleanup clear cleared click clock cloud
            collect collection color colour combine command comment commit common compare compatible component
            compress compute concurrent condition configure conflict consider consistent constant construct
            consume contain container contains continue continued control controls controller convert counter
            course cover critical cursor custom cut cycle
            daemon damage database decide decision declare decrease defer deferred define defined definition
            degrade deliver delivered demand depend dependency deprecated depth describe description design
            desired destroy destroyed detail details detect detected determine develop diff differ digit
            direct direction directly discard dispatch display distance distinct divide document double
            drain draw drive driver due dummy dump dumped duration
            each eager edge edit effect effective element emit endpoint engine enough ensure enter entire
            environment equal equivalent escape establish estimate evaluate exact example exceed except
            exchange exclude exclusive exist existing exists expand expensive expire expiry expiration explicit
            export expose express extend extension extra extract
            face factor fall fallback feature figure fill filter fine fix flag flags flat flow focus fold
            force foreground form forward freeze frequency front function further
            gap gate general generate generation generic goal graph greater group grow guess
            halt hand hang happen hard head health height held help hidden hide hint hit hold hook hot
            icon idea identify identity image immediate impact implement import important improve include
            incoming increase indicate individual inherit inline inner insert inside instead integer integrity
            interface invoke iterate
            jump label labels lag language latest layer layout lead leak learn legacy life light literal live
            locate location logic loop loss
            machine maintain major manage manager mapper match matter mean measure media medium member menu
            merge meta metric metrics middle migrate mime minor mirror miss mute
            nest node noise normal note notes nothing something anything everything notice notify
            observe obtain omit operate optimize optional order origin original outer outgoing outside
            override overwrite
            pack package packet pad panel parent part pass passed past pattern peak percent perform persist
            persistent pick piece place plain plan plugin point poll pool pop positive post potential prefer
            prefix prepare preserve press prevent print prior priority probe proceed produce program programs
            project promote prompt proper property protect provide provider publish purge purpose put
            query question quick quiet quit
            race random rebuild recent recognize recover reduce refer reference refresh region regular relative
            reload remain render repair replay repository represent reserve resize respect rest restart
            restrict retain reuse reverse review revoke rewrite role roll root rotate route
            safe scale scan schedule scheme score screen script search section sense separate sequence serial
            serve setup several shape share shared shift side silent simple site sleep slot snapshot soft sort
            space span special specific speed split stable standard stat stats statistic stay stays store strict
            strip structure stub style sub subject submit subscribe suffix suggest suitable summary supply
            suppress surface suspend suspended swap syntax
            tag tags template term terminate test tests threshold throw tick tie title together tool tools top
            topic touch transform transient translate trap tree trigger trim tune turn
            undo unit unless unpack unused upload upper usage usual utility unchanged
            validate variable variant various view visible
            walk want watch way weak weight well whether white wide width wipe wire work worker workers world
            wrap yield zone
            alias aliases ip mac ws wss put patch post get head
            sessionid userid clientid accountid loginid ownerid playerid trackid contextid
            become became country std boost asio beast decrypt decrypted encrypt encrypted
            """,
            // ---- time and units
            """
            ms sec secs min mins hz khz db ch bit bits bytes kb mb gb percent utc gmt local
            today yesterday tomorrow week weeks month months year years ago
            """,
            // ---- a log's punctuation-like words
            """
            com net org co io www localhost json xml txt log sock pid
            v1 v2 v3 me
            word words
            """,
        ).forEach { block -> block.split(Regex("""\s+""")).filter(String::isNotBlank).forEach { add(it) } }
    }

    /** The endings English adds to a word of the list. */
    private val endings = listOf("ing", "ers", "er", "ed", "es", "ly", "s", "d")

    private val lettersThenNumber = Regex("""([a-z]+)(\d{1,3})""")
    private val camelParts = Regex("""[A-Z]+(?![a-z])|[A-Z]?[a-z]+|\d+""")

    /** Two words of the list written as one, each of three letters or more: devicename, accesstoken. */
    private fun joined(word: String): Boolean {
        if (word.length < 6 || !word.all { it in 'a'..'z' }) return false
        return (3..word.length - 3).any { plain(word.substring(0, it)) && plain(word.substring(it)) }
    }

    private fun plain(word: String): Boolean {
        if (word in words) return true
        if (word.length >= 4 && word.endsWith("ies") && word.dropLast(3) + "y" in words) return true
        if (word.length >= 4 && word.endsWith("ied") && word.dropLast(3) + "y" in words) return true
        for (ending in endings) {
            if (word.length <= ending.length + 2 || !word.endsWith(ending)) continue
            val base = word.dropLast(ending.length)
            if (base in words) return true
            if (ending in setOf("ing", "ed", "er", "ers")) {
                // stopped, skipping: the consonant doubled; closing, closed: the «e» dropped.
                if (base.length >= 3 && base.last() == base[base.length - 2] && base.dropLast(1) in words) return true
                if ("${base}e" in words) return true
            }
        }
        return false
    }

    /** Whether [word] (letters and digits only) is known: see the class. */
    fun knows(word: String): Boolean {
        if (word.length == 1) return true
        val lower = word.lowercase(Locale.ROOT)
        if (plain(lower) || joined(lower)) return true
        lettersThenNumber.matchEntire(lower)?.let { m ->
            val letters = m.groupValues[1]
            if (letters.length == 1 || plain(letters)) return true
        }
        val parts = camelParts.findAll(word).map { it.value }.toList()
        if (parts.size > 1 && parts.joinToString("") == word) {
            return parts.all { part ->
                if (part.all(Char::isDigit)) part.length <= 3 else part.length >= 2 && part.lowercase(Locale.ROOT).let { plain(it) || joined(it) }
            }
        }
        return false
    }
}
