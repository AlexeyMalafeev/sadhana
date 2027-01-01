package sadhana.app.data

import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import sadhana.app.listen.resolveMusic
import sadhana.core.audio.ChoirArrangement
import sadhana.core.audio.MehfilArrangement
import sadhana.core.audio.MehfilVersion
import sadhana.core.audio.MusicPreset
import sadhana.core.audio.scales
import sadhana.core.library.PosePlacement
import sadhana.core.model.Focus
import sadhana.core.model.Style
import sadhana.core.run.SpokenInstructions
import sadhana.core.plan.Preferences

class BackupTest {
    @Test fun retiredChoicesMoveButSavedPerformancesStay() {
        for ((old, replacement) in listOf(MusicPreset.SHRUTI to MusicPreset.SHRUTI_BELLS,
            MusicPreset.BANSURI_SOLO to MusicPreset.BANSURI)) {
            assertEquals(replacement, Settings(music = old).currentMusicChoices().music)
            assertTrue(old !in MusicPreset.playable && replacement in MusicPreset.playable)
            assertEquals(old, MusicPiece(old.name, 5).presetOrNull())
        }
        val old = MusicPiece("MEHFIL", 50, arrangement = "DARBAR", mehfilVersion = "COURTYARD")
        assertEquals(.75, old.options().courtyardSpeed)
        assertEquals(old, MusicPiece(MusicPreset.MEHFIL, old.seed, old.options()))
        val current = Settings().newMusicOptions(MusicPreset.MEHFIL, MusicPreset.MEHFIL, null)
        assertEquals(.9, MusicPiece(MusicPreset.MEHFIL, 50, current).options().courtyardSpeed)
        assertEquals(MusicPreset.MYSTICAL, MusicPiece("MYSTICAL", 1).presetOrNull())
        assertEquals(MusicPreset.MYSTICAL_II, MusicPiece("MYSTICAL", 1, revisedInstrument = true).presetOrNull())
        assertTrue(!MusicPiece("SHRUTI_BELLS", 1, tabla = true).options().tabla)
        val settings = Settings(freeMinutes = 37, meditationSec = 120)
        val piece = MusicPiece(MusicPreset.MYSTICAL, 1, settings.musicOptions())
        val record = rec(1, emptyList()).copy(freePractice = true, music = piece)
        val restored = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), listOf(record), "test")))
        assertEquals(record, restored.history.single().toRecord())
        assertEquals(settings, restored.settings)
        assertTrue(!piece.options().legacyInstruments)
    }

    @Test fun learnedPosesRetainLegacyInversionChoicesAndRoundTrip() {
        val old = kotlinx.serialization.json.Json.decodeFromString(Settings.serializer(), """{"learnedInversions":["plough"]}""")
        assertEquals(setOf("plough"), old.learnedPoses)
        val settings = old.copy(learnedPoses = old.learnedPoses + "rooster")
        val data = Backup.encode(Backup.create(settings, Preferences(), emptyList(), "test"))
        assertEquals(settings, Backup.decode(data).settings)
    }

    @Test fun voiceVolumeIsIndependentAndSurvivesBackup() {
        val settings = Settings(voiceVolume = 0.3f, musicVolume = 0.8f, natureVolume = 0f)
        val session = rec(1, emptyList()).copy(sunRounds = 0, savasanaOnly = true)
        val data = Backup.encode(Backup.create(settings, Preferences(), listOf(session), "test"))
        val restored = Backup.decode(data)
        assertEquals(session, restored.history.single().toRecord())
        assertEquals(settings, restored.settings)
        assertEquals(1f, kotlinx.serialization.json.Json.decodeFromString(Settings.serializer(), "{}").voiceVolume)
    }

    private val zone = ZoneId.of("Europe/London")
    private fun rec(t: Long, poses: List<String> = listOf("triangle")) =
        SessionRecord(t, Style.HATHA, Focus.BALANCED, 900, poses, finished = true, sunRounds = 2)

    @Test fun historyAndBackupKeepCompletedSidesAndLeaveEarlierCountsAlone() {
        val json = kotlinx.serialization.json.Json
        val old = json.decodeFromString<SessionRecord>(
            """{"startedAt":1,"style":"HATHA","focus":"BALANCED","durationSec":60,"poseIds":["triangle"],"finished":true}""")
        assertEquals(1, old.poseCount)
        assertTrue(old.poseHolds.isEmpty())
        val current = rec(2, listOf("mountain", "triangle", "tree")).copy(poseHolds = listOf(1, 2, 1))
        assertEquals(4, current.poseCount)
        assertEquals(current, json.decodeFromString<SessionRecord>(json.encodeToString(SessionRecord.serializer(), current)))
        val encoded = Backup.encode(Backup.create(Settings(), Preferences(), listOf(current, old), "test"))
        val restored = Backup.decode(encoded.replace(Regex(""",\s*"poseHolds": \[]"""), ""))
        assertEquals(listOf(current, old), restored.history.map { it.toRecord() })
        assertEquals(listOf("Mountain Pose", "Triangle", "Tree"), restored.history.first().poseNames)
    }

    @Test fun majesticClarinetFollowsMelodiesForDirectAndShuffledPieces() {
        val preset = MusicPreset.MAJESTIC
        val skip = (MusicPreset.playable - preset).map { it.name }.toSet()
        for (choice in listOf(preset, MusicPreset.SHUFFLE)) {
            val settings = Settings(music = choice, shuffleSkip = skip)
            val resolved = resolveMusic(choice, skip = skip)
            assertEquals(preset, resolved)
            val clarinet = MusicPiece(resolved, 42, settings.newMusicOptions(choice, resolved, null))
            assertTrue(clarinet.memory && clarinet.revisedInstrument)
            assertEquals(null, clarinet.dayPart)
            val off = settings.copy(melodies = false)
            val strings = MusicPiece(resolved, 42, off.newMusicOptions(choice, resolved, null))
            assertEquals(clarinet.copy(memory = false), strings)
            assertTrue(off.labOptions(preset, clarinet.options()) { it.copy(dynamics = false) }.memory)
            assertEquals(false, settings.labOptions(preset, clarinet.options()) { it.copy(melodies = false) }.memory)
        }
    }

    @Test fun celestialKeepsEachPhraseStyleThroughBackupAndLabChanges() {
        val preset = MusicPreset.CELESTIAL
        val settings = Settings()
        val preview = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>("""{"preset":"CELESTIAL","seed":42}""")
        val previous = preview.copy(revisedInstrument = true)
        val fresh = MusicPiece(preset, 42, settings.newMusicOptions(preset, preset, null))
        assertTrue(preview.options().legacyInstruments && !previous.options().legacyInstruments)
        assertTrue(!previous.options().variedCelestial && fresh.options().variedCelestial)
        val pieces = listOf(preview, previous, fresh)
        val saved = pieces.map { SavedMusic(it, 1) }
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val restored = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), history, "test", savedMusic = saved)))
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
        for (piece in pieces) {
            assertEquals(piece, MusicPiece(preset, piece.seed, piece.options()))
            val changed = settings.labOptions(preset, piece.options()) { it.copy(dynamics = !piece.dynamics) }
            assertEquals(piece.copy(dynamics = !piece.dynamics), MusicPiece(preset, piece.seed, changed))
        }
    }

    @Test fun majesticKeepsItsInstrumentsAndPhrasingInSavedMusicAndHistory() {
        val preset = MusicPreset.MAJESTIC
        val settings = Settings()
        val drum = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>("""{"preset":"MAJESTIC","seed":42}""")
        val horns = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>("""{"preset":"MAJESTIC","seed":42,"revisedInstrument":true}""")
        val clarinet = MusicPiece(preset, 42, settings.newMusicOptions(preset, preset, null))
        assertTrue(drum.options().legacyInstruments && !horns.options().legacyInstruments)
        assertEquals(drum, MusicPiece(preset, drum.seed, drum.options().copy(memory = true)))
        for (piece in listOf(drum, horns)) {
            assertEquals(false, piece.options().memory)
            val changed = settings.labOptions(preset, piece.options()) { it.copy(dynamics = true) }
            assertEquals(piece.copy(dynamics = true), MusicPiece(preset, piece.seed, changed))
            val toggled = settings.labOptions(preset, piece.options()) { it.copy(melodies = true) }
            assertEquals(piece.copy(memory = piece == horns), MusicPiece(preset, piece.seed, toggled))
        }
        assertTrue(!horns.options().variedEnsemble && clarinet.variedEnsemble)
        val pieces = listOf(drum, horns, horns.copy(memory = true), clarinet.copy(memory = false), clarinet)
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val saved = pieces.map { SavedMusic(it, 1) }
        val restored = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), history, "test", savedMusic = saved)))
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
        for (piece in pieces) assertEquals(piece, MusicPiece(preset, piece.seed, piece.options()))
    }

    @Test fun courtyardKeepsOldAndNewPhrasesInSavedMusicAndHistory() {
        val preset = MusicPreset.MEHFIL
        val settings = Settings(mehfilArrangement = MehfilArrangement.DIALOGUE)
        val fresh = MusicPiece(preset, 26, settings.newMusicOptions(preset, preset, null))
        val previous = fresh.copy(variedEnsemble = false)
        assertTrue(fresh.variedEnsemble && !previous.options().variedEnsemble)
        val pieces = listOf(previous.copy(courtyardSpeed = null), previous, fresh)
        val saved = pieces.map { SavedMusic(it, 1) }
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val restored = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), history, "test", savedMusic = saved)))
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
        for (piece in pieces) {
            assertEquals(piece, MusicPiece(preset, piece.seed, piece.options()))
            val changed = settings.labOptions(preset, piece.options()) { it.copy(dynamics = !piece.dynamics) }
            assertEquals(piece.variedEnsemble, changed.variedEnsemble)
        }
    }

    @Test fun mehfilVersionsSurviveBackupAndOlderPiecesDefaultToOriginal() {
        val preset = MusicPreset.MEHFIL
        for (version in MehfilVersion.entries) {
            val s = Settings(mehfilArrangement = MehfilArrangement.DARBAR)
            val piece = MusicPiece(preset, 50, s.newMusicOptions(preset, preset, null).copy(mehfilVersion = version))
            val saved = listOf(SavedMusic(piece, 1))
            val restored = Backup.decode(Backup.encode(Backup.create(s, Preferences(), emptyList(), "test", savedMusic = saved)))
            assertEquals(s, restored.settings)
            assertEquals(version, restored.savedMusic.single().piece.options().mehfilVersion)
            assertEquals(null, piece.copy(mehfilVersion = "UNKNOWN").presetOrNull())
            assertEquals(MehfilVersion.ORIGINAL, piece.copy(mehfilVersion = null).options().mehfilVersion)
        }
    }

    @Test fun mehfilKeepsTheArrangementAndItsOwnPercussionSwitch() {
        val preset = MusicPreset.MEHFIL
        assertTrue(Settings().mehfilPercussion)
        for (a in MehfilArrangement.entries) {
            val settings = Settings(music = preset, mehfilArrangement = a, mehfilPercussion = false, tabla = true)
            val options = settings.newMusicOptions(preset, preset, null)
            val piece = MusicPiece(preset, 42, options)
            val saved = listOf(SavedMusic(piece, 1))
            val backup = Backup.create(settings, Preferences(), emptyList(), "test", savedMusic = saved)
            val restored = Backup.decode(Backup.encode(backup))
            assertEquals(settings, restored.settings)
            val replay = restored.savedMusic.single().piece
            assertEquals(preset, replay.presetOrNull())
            assertEquals(MehfilVersion.COURTYARD, replay.options().mehfilVersion)
            assertEquals(a, replay.options().mehfil)
            assertEquals(false, replay.options().mehfilPercussion)
            assertEquals(piece, MusicPiece(preset, 42, replay.options()))
            val next = Settings().newMusicOptions(MusicPreset.SHUFFLE, preset, null, a.name)
            assertEquals(MehfilVersion.COURTYARD, next.mehfilVersion)
            assertTrue(next.mehfil != null && next.mehfil != a)
        }
        assertEquals(null, MusicPiece(preset.name, 42, arrangement = "UNKNOWN").presetOrNull())
    }

    @Test fun choirIsOneShuffleChoiceAndNeverRepeatsTheLastArrangement() {
        val choir = MusicPreset.ENSEMBLE
        assertEquals(1, MusicPreset.playable.count { it == choir })
        val skip = (MusicPreset.playable - choir).map { it.name }.toSet()
        assertEquals(choir, resolveMusic(MusicPreset.SHUFFLE, skip = skip))
        for (a in ChoirArrangement.entries) {
            for (choice in listOf(choir, MusicPreset.SHUFFLE)) {
                val fixed = Settings(choirArrangement = a)
                assertEquals(a, fixed.newMusicOptions(choice, choir, a).arrangement)
                repeat(40) {
                    val next = Settings().newMusicOptions(choice, choir, a).arrangement
                    assertTrue(next != null && next != a)
                }
            }
        }
    }

    @Test fun choirKeepsOldAndNewCelloPhrasesAcrossShuffleLabChangesAndBackup() {
        val choir = MusicPreset.ENSEMBLE
        val cello = setOf(ChoirArrangement.CELLO, ChoirArrangement.CELLO_HARP, ChoirArrangement.CONTEMPLATIVE)
        val pieces = mutableListOf<MusicPiece>()
        for (a in ChoirArrangement.entries) {
            val settings = Settings(choirArrangement = a)
            val fresh = MusicPiece(choir, 42, settings.newMusicOptions(choir, choir, null))
            assertEquals(a in cello, fresh.variedCello)
            assertEquals(fresh, MusicPiece(choir, 42, settings.newMusicOptions(MusicPreset.SHUFFLE, choir, null)))
            if (a !in cello) continue
            val old = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>(
                """{"preset":"ENSEMBLE","seed":42,"arrangement":"${a.name}","dynamics":true}""")
            assertTrue(!old.options().variedCello && fresh.options().variedCello)
            for (piece in listOf(old, fresh)) {
                assertEquals(piece, MusicPiece(choir, piece.seed, piece.options()))
                val changed = Settings().labOptions(choir, piece.options()) { it.copy(pureTuning = true) }
                assertEquals(piece.variedCello, changed.variedCello)
                pieces += piece
            }
        }
        val saved = pieces.map { SavedMusic(it, 1) }
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val restored = Backup.decode(Backup.encode(Backup.create(Settings(), Preferences(), history, "test", savedMusic = saved)))
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
    }

    @Test fun choirBackupsKeepTheActualArrangementAndBothOriginalPerformances() {
        val choir = MusicPreset.ENSEMBLE
        val old = listOf(MusicPreset.CHOIR, MusicPreset.CHOIR_UPLIFTING)
        for (preset in old) {
            assertTrue(preset !in MusicPreset.playable)
            val migrated = Settings(music = preset, shuffleSkip = old.map { it.name }.toSet()).currentMusicChoices()
            assertEquals(choir, migrated.music)
            assertEquals(setOf(choir.name), migrated.shuffleSkip)
            assertEquals(preset, MusicPiece(preset.name, 42).presetOrNull())
        }
        val settings = Settings(music = choir, choirArrangement = ChoirArrangement.CELESTIAL)
        val pieces = ChoirArrangement.entries.map { a ->
            MusicPiece(choir, 42, settings.musicOptions().copy(arrangement = a))
        } + old.map { MusicPiece(it.name, 42) }
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val saved = pieces.map { SavedMusic(it, 1) }
        val restored = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), history, "test", savedMusic = saved)))
        assertEquals(settings, restored.settings)
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
        for (piece in pieces) assertEquals(piece, MusicPiece(piece.presetOrNull()!!, piece.seed, piece.options()))
        assertEquals(null, MusicPiece(choir.name, 42, arrangement = "UNKNOWN").presetOrNull())
    }

    @Test fun tablaBelongsOnlyToPiecesThatPlayItAndSurvivesBackup() {
        assertEquals(false, Settings().tabla)
        assertEquals(false, MusicPiece("BANSURI", 42).options().tabla)
        val legacy = MusicPiece("BANSURI", 42, tabla = true).options()
        assertEquals(false, legacy.meteredFlute)
        assertEquals(false, legacy.melodyEcho)
        val settings = Settings(tabla = true)
        val saved = MusicPreset.playable.map { preset ->
            val piece = MusicPiece(preset, 42, settings.musicOptions())
            assertEquals(preset in MusicPreset.withTabla, piece.options().tabla)
            val fresh = settings.newMusicOptions(MusicPreset.SHUFFLE, preset, null)
            assertEquals(preset in MusicPreset.withEcho, fresh.melodyEcho)
            assertEquals(fresh.melodyEcho, piece.options().melodyEcho)
            assertEquals(preset == MusicPreset.BANSURI, piece.meteredFlute)
            assertEquals(preset in MusicPreset.revisedInstruments || preset == MusicPreset.MYSTICAL_II, piece.revisedInstrument)
            assertEquals(preset, piece.presetOrNull())
            assertEquals(false, piece.options().legacyInstruments)
            if (preset in MusicPreset.revisedInstruments) {
                assertTrue(MusicPiece(preset.name, 42).options().legacyInstruments)
            }
            assertEquals(piece, MusicPiece(preset, 42, piece.options()))
            SavedMusic(piece, 1)
        }
        val history = listOf(rec(1).copy(music = saved.first { it.piece.tabla }.piece))
        val backup = Backup.create(settings, Preferences(), history, "test", savedMusic = saved)
        val restored = Backup.decode(Backup.encode(backup))
        assertTrue(restored.settings.tabla)
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
    }

    @Test fun roundTrip() {
        val settings = Settings(music = MusicPreset.BANSURI_SOLO, sunRounds = 3, spokenInstructions = SpokenInstructions.FULL,
            posePlacements = mapOf("triangle" to PosePlacement.COPY), transferHoldSec = mapOf("triangle" to 90))
        val prefs = Preferences(excluded = setOf("headstand"), favorites = setOf("triangle"))
        val piece = MusicPiece(MusicPreset.BANSURI_SOLO, -42L, settings.musicOptions(7).copy(pureTuning = true))
        val history = listOf(rec(2_000_000_000_000).copy(music = piece), rec(1_900_000_000_000, listOf("y_from_triangle", "y_butterfly", "no_such_pose")))
        val saved = listOf(SavedMusic(piece, 5), SavedMusic(MusicPiece("A_PRESET_FROM_THE_FUTURE", 1), 4))
        val text = Backup.encode(Backup.create(settings, prefs, history, "1.1.0", now = 2_000_000_100_000, zone = zone, savedMusic = saved))
        assertTrue("\"date\": \"2033-05-18 04:33\"" in text, text)
        assertTrue("\"Triangle" in text, text)
        val b = Backup.decode(text)
        assertEquals(settings, b.settings)
        assertEquals(listOf("triangle"), b.favorites)
        assertEquals(listOf("headstand"), b.excluded)
        assertEquals(history, b.history.map { it.toRecord() })
        assertEquals(saved, b.savedMusic)
        assertEquals(listOf("Triangle", "Butterfly", "no_such_pose"), b.history.last().poseNames)
        assertEquals(settings.musicOptions(7).copy(pureTuning = true), piece.options())
    }

    @Test fun manualPracticeKeepsItsDateAndFillsAStreakGapAfterRestore() {
        val today = LocalDate.of(2026, 11, 19)
        val systemZone = ZoneId.systemDefault()
        val guided = listOf(today, today.minusDays(2)).map { date ->
            rec(date.atTime(3, 0).atZone(systemZone).toInstant().toEpochMilli())
        }
        val yesterday = today.minusDays(1)
        val manual = rec(5, emptyList()).copy(manualDate = yesterday.toString(), sunRounds = 0)
        val encoded = Backup.encode(Backup.create(Settings(), Preferences(), listOf(manual), "test", zone = zone))
        val restored = Backup.decode(encoded).history.single().toRecord()

        assertEquals(manual, restored)
        assertEquals(yesterday, Store.dayOf(restored))
        assertEquals(1, Store.streak(guided, today))
        val history = Backup.mergeHistory(guided, listOf(restored, manual))
        assertEquals(3, history.size)
        assertEquals(3, Store.streak(history, today))
    }

    @Test fun earlyMorningHistoryUsesTheStartTimeAndSurvivesRestore() {
        val date = LocalDate.of(2026, 11, 30)
        val times = listOf(date.atTime(0, 0), date.atTime(2, 0), date.atTime(2, 59, 59), date.atTime(3, 0))
        val records = times.map { rec(it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
        val backup = Backup.create(Settings(), Preferences(), records, "old")
        val restored = Backup.decode(Backup.encode(backup)).history.map { it.toRecord() }
        assertEquals(records, restored)
        assertEquals(List(3) { date.minusDays(1) } + date, restored.map(Store::dayOf))
        assertEquals(2, Store.streak(restored, date))

        // London skips an hour in spring. At 03:00 local the new practice day has begun.
        val spring = LocalDate.of(2026, 3, 29)
        assertEquals(spring.minusDays(1), Store.practiceDay(spring.atTime(2, 59).atZone(zone)))
        assertEquals(spring, Store.practiceDay(spring.atTime(3, 0).atZone(zone)))
    }

    @Test fun mergeSkipsDuplicatesAndSorts() {
        val merged = Backup.mergeHistory(listOf(rec(30), rec(10)), listOf(rec(20), rec(10, listOf("other"))))
        assertEquals(listOf(30L, 20L, 10L), merged.map { it.startedAt })
        assertEquals(listOf("triangle"), merged.last().poseIds) // the phone's copy wins
    }

    @Test fun handpanVersionsSurviveShuffleLabChangesAndBackup() {
        val pieces = mutableListOf<MusicPiece>()
        for (preset in listOf(MusicPreset.HANDPAN, MusicPreset.HANDPAN_GROOVES)) {
            val settings = Settings()
            val fresh = MusicPiece(preset, 42, settings.newMusicOptions(MusicPreset.SHUFFLE, preset, null))
            assertTrue(fresh.variedHandpan && fresh.revisedInstrument)
            val earlier = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>(
                """{"preset":"${preset.name}","seed":42,"revisedInstrument":true,"scale":"LYDIAN"}""")
            assertTrue(!earlier.options().variedHandpan && !earlier.options().legacyInstruments)
            for (piece in listOf(MusicPiece(preset.name, 42), earlier, fresh)) {
                val options = piece.options()
                assertEquals(piece, MusicPiece(preset, 42, options))
                val lab = settings.labOptions(preset, options) { it.copy(dynamics = !it.dynamics) }
                assertEquals(piece.variedHandpan, lab.variedHandpan)
                pieces += piece
            }
        }
        val saved = pieces.map { SavedMusic(it, 1) }
        val history = pieces.mapIndexed { i, piece -> rec(i.toLong()).copy(music = piece) }
        val restored = Backup.decode(Backup.encode(Backup.create(Settings(), Preferences(), history, "test", savedMusic = saved)))
        assertEquals(saved, restored.savedMusic)
        assertEquals(history, restored.history.map { it.toRecord() })
    }

    @Test fun replayAndBackupIgnoreOnlyTheRetiredShrutiBellsTablaFlag() {
        val old = MusicPiece("SHRUTI_BELLS", 153, tabla = true)
        val replay = MusicPiece(MusicPreset.SHRUTI_BELLS, old.seed, old.options())
        assertEquals(old.playbackKey, replay.playbackKey)
        val fresh = replay.copy(revisedInstrument = true)
        val saved = SavedMusic(old, 2)
        val merged = Backup.mergeSavedMusic(listOf(saved), listOf(SavedMusic(replay, 3), SavedMusic(fresh, 1)))
        assertEquals(listOf(saved, SavedMusic(fresh, 1)), merged)
        assertEquals(2, Backup.mergeSavedMusic(emptyList(), merged + SavedMusic(replay, 3)).size)
        for (preset in MusicPreset.withTabla) {
            val tabla = old.copy(preset = preset.name)
            assertTrue(tabla.playbackKey != tabla.copy(tabla = false).playbackKey)
        }
    }

    @Test fun mergeSavedMusicSkipsDuplicates() {
        val a = MusicPiece("DRONE", 1); val b = MusicPiece("DRONE", 2); val pure = a.copy(pureTuning = true)
        val merged = Backup.mergeSavedMusic(listOf(SavedMusic(a, 10)), listOf(SavedMusic(a, 99), SavedMusic(b, 20), SavedMusic(pure, 5)))
        assertEquals(listOf(b, a, pure), merged.map { it.piece })
        assertEquals(10L, merged[1].savedAt) // the phone's copy wins
    }

    @Test fun backupsFromBeforeSavedMusicStillRestore() {
        val old = Backup.encode(Backup.create(Settings(), Preferences(), listOf(rec(5)), "1.4.0", zone = zone))
            .replace(Regex("""\s*"spokenInstructions": "OFF","""), "")
            .replace(Regex(""",\s*"savedMusic": \[]"""), "").replace(Regex(""",\s*"music": null"""), "")
            .replace(Regex(""",\s*"manualDate": null"""), "")
            .replace(Regex("""\s*"shuffleSkip": \[],"""), "")
            .replace(Regex(""",\s*"posePlacements": \{\}"""), "")
            .replace(Regex(""",\s*"transferHoldSec": \{\}"""), "")
        assertTrue("spokenInstructions" !in old && "savedMusic" !in old && "\"music\": null" !in old && "shuffleSkip" !in old, old)
        val b = Backup.decode(old)
        assertEquals(emptyList(), b.savedMusic)
        assertEquals(SpokenInstructions.OFF, b.settings.spokenInstructions)
        assertEquals(emptyMap(), b.settings.posePlacements)
        assertEquals(emptyMap(), b.settings.transferHoldSec)
        assertEquals(null, b.history.single().music)
    }

    @Test fun pieceKnowsItsPreset() {
        assertEquals(MusicPreset.BANSURI, MusicPiece("BANSURI", 1).presetOrNull())
        assertEquals(null, MusicPiece("SHUFFLE", 1).presetOrNull())
        assertEquals(null, MusicPiece("GONE", 1).presetOrNull())
        val pure = sadhana.core.audio.MusicOptions(pureTuning = true)
        assertEquals(true, MusicPiece(MusicPreset.BANSURI, 1, pure).pureTuning)
        assertEquals(false, MusicPiece(MusicPreset.KALIMBA, 1, pure).pureTuning)
    }

    @Test fun pieceKeepsItsRagaAndMemory() {
        val o = Settings().musicOptions(hour = 7)
        assertEquals(sadhana.core.audio.DayPart.MORNING, o.dayPart)
        assertEquals(true, o.memory)
        // Recorded only where they change the music, and read back as they were.
        val flute = MusicPiece(MusicPreset.BANSURI, 1, o)
        assertEquals("MORNING", flute.dayPart)
        assertEquals(o, flute.options())
        assertEquals(false, MusicPiece(MusicPreset.TANPURA, 1, o).memory)
        assertEquals("MORNING", MusicPiece(MusicPreset.TANPURA, 1, o).dayPart)
        assertEquals(MusicPiece("KALIMBA", 1, dynamics = true, melodyEcho = true), MusicPiece(MusicPreset.KALIMBA, 1, o.copy(alternateScale = false)))
        // Switched off, and in pieces from before v1.8.0, nothing changes.
        val off = Settings(melodies = false, ragaByTime = false).musicOptions(hour = 7)
        assertEquals(sadhana.core.audio.MusicOptions(dynamics = true), off)
        assertEquals(sadhana.core.audio.MusicOptions(melodyEcho = false), MusicPiece("BANSURI", 1).options())
        assertEquals(null, MusicPiece("BANSURI", 1, dayPart = "A_TIME_FROM_THE_FUTURE").options().dayPart)
    }

    @Test fun oldAndNewScaleChoicesSurviveReplayAndBackup() {
        for (preset in MusicPreset.playable.filter { it.scales.isNotEmpty() }) {
            val options = Settings().musicOptions(9)
            val pieces = (1L..256L).map { MusicPiece(preset, it, options) }
            assertEquals(preset.scales.map { it.name }.toSet(), pieces.map { it.scale }.toSet())
            val oldJson = """{"preset":"${preset.name}","seed":10}"""
            val old = kotlinx.serialization.json.Json.decodeFromString<MusicPiece>(oldJson)
            assertEquals(false, old.options().alternateScale)
            assertEquals(old, MusicPiece(preset, old.seed, old.options()))
            val legacy = if (preset in listOf(MusicPreset.NIGHT, MusicPreset.KALIMBA))
                listOf(old, old.copy(alternateScale = true)) else listOf(old)
            val saved = (pieces + legacy).map { SavedMusic(it, 1) }
            val backup = Backup.create(Settings(), Preferences(), emptyList(), "test", savedMusic = saved)
            val restored = Backup.decode(Backup.encode(backup)).savedMusic
            assertEquals(saved, restored)
            for ((piece) in restored) assertEquals(piece, MusicPiece(preset, piece.seed, piece.options()))
        }
    }

    @Test fun customMixSurvivesBackupAndKeepsItsLayers() {
        val settings = Settings(music = MusicPreset.CUSTOM, mixGround = sadhana.core.audio.Ground.SHRUTI,
            mixVoice = sadhana.core.audio.MixVoice.BANSURI, shuffleMixes = true)
        val piece = MusicPiece(MusicPreset.CUSTOM, 123L, settings.musicOptions(7))
        val backup = Backup.decode(Backup.encode(Backup.create(settings, Preferences(), listOf(rec(5).copy(music = piece)),
            "test", zone = zone, savedMusic = listOf(SavedMusic(piece, 6)))))
        assertEquals(settings, backup.settings)
        assertEquals(piece, backup.savedMusic.single().piece)
        assertEquals(piece, backup.history.single().toRecord().music)
        assertEquals(settings.musicOptions(7).copy(melodyEcho = false), piece.options())
        assertEquals(MusicPreset.CUSTOM, piece.presetOrNull())
        assertEquals(null, piece.copy(voice = "FUTURE_INSTRUMENT").presetOrNull())
    }

    @Test fun shuffleOnlyIncludesMixesWhenEnabled() {
        val random = kotlin.random.Random(4)
        repeat(100) { assertTrue(sadhana.app.listen.resolveMusic(MusicPreset.SHUFFLE, random = random) != MusicPreset.CUSTOM) }
        val skip = MusicPreset.playable.map { it.name }.toSet()
        assertEquals(MusicPreset.CUSTOM, sadhana.app.listen.resolveMusic(MusicPreset.SHUFFLE, skip = skip, mixes = true))
    }

    @Test fun rejectsOtherFiles() {
        assertFailsWith<Backup.Invalid> { Backup.decode("not json") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"settings":{}}""") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"format":"sadhana-backup","version":2}""") }
        assertFailsWith<Backup.Invalid> { Backup.decode("""{"format":"sadhana-backup","version":1,"settings":{"style":"PILATES"}}""") }
    }

    @Test fun ignoresUnknownFieldsFromLaterMinorVersions() {
        val text = Backup.encode(Backup.create(Settings(), Preferences(), listOf(rec(5)), "1.1.0", zone = zone))
            .replaceFirst("{", "{\n  \"somethingNew\": 1,")
        assertEquals(1, Backup.decode(text).history.size)
    }
}
