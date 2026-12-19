package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

class AudioAnalyzerTest {
    @Test
    fun fftPlacesBinCenteredSineAtExpectedFrequencyBin() {
        val size = 1024
        val expectedBin = 37
        val real = DoubleArray(size) { index -> sin(2.0 * PI * expectedBin * index / size) }
        val imaginary = DoubleArray(size)
        AudioAnalyzer.fftInPlace(real, imaginary)
        var peakBin = 1
        var peakEnergy = 0.0
        for (bin in 1 until size / 2) {
            val energy = real[bin] * real[bin] + imaginary[bin] * imaginary[bin]
            if (energy > peakEnergy) {
                peakEnergy = energy
                peakBin = bin
            }
        }
        assertEquals(expectedBin.toLong(), peakBin.toLong())
        assertEquals(size.toDouble() * size / 4.0, peakEnergy, 0.001)
    }

    @Test
    fun fftImpulseHasFlatMagnitudeAcrossBins() {
        val size = 256
        val real = DoubleArray(size)
        val imaginary = DoubleArray(size)
        real[0] = 1.0
        AudioAnalyzer.fftInPlace(real, imaginary)
        for (bin in real.indices) {
            val magnitude = real[bin] * real[bin] + imaginary[bin] * imaginary[bin]
            assertEquals("Unexpected magnitude at bin $bin", 1.0, magnitude, 1e-9)
        }
    }

    @Test
    fun bpmDetectorDoesNotDoubleGenuineSlowTempo() {
        val expectedBpm = 70
        val detected = AudioAnalyzer.detectBpm(clickTrack(expectedBpm, 24)).first
        assertTrue("Expected about $expectedBpm BPM but detected $detected", kotlin.math.abs(expectedBpm - detected) <= 2)
    }

    @Test
    fun bpmDetectorDoesNotHalveGenuineFastTempo() {
        val expectedBpm = 180
        val detected = AudioAnalyzer.detectBpm(clickTrack(expectedBpm, 16)).first
        assertTrue("Expected about $expectedBpm BPM but detected $detected", kotlin.math.abs(expectedBpm - detected) <= 3)
    }

    @Test
    fun keyDetectorRecognizesMajorProgressionWithPositiveTuningOffset() {
        val result = AudioAnalyzer.detectKey(chordProgression(minor = false, tuningCents = 30.0))
        assertEquals(0L, result.first.toLong())
        assertTrue("Expected major mode but detected minor", result.second)
    }

    @Test
    fun keyDetectorRecognizesMinorProgressionWithNegativeTuningOffset() {
        val result = AudioAnalyzer.detectKey(chordProgression(minor = true, tuningCents = -30.0))
        assertEquals("Expected A minor root but detected root index ${result.first} and mode ${result.second}", 9L, result.first.toLong())
        assertTrue("Expected minor mode but detected root index ${result.first} and mode ${result.second}", !result.second)
    }

    @Test
    fun keyDetectorRecognizesAllTwentyFourMajorAndMinorKeys() {
        for (minor in listOf(false, true)) {
            for (root in 0 until 12) {
                val result = AudioAnalyzer.detectKey(chordProgression(minor, 0.0, root))
                assertEquals("Wrong root for mode=$minor root=$root: $result", root.toLong(), result.first.toLong())
                assertEquals("Wrong mode for mode=$minor root=$root: $result", !minor, result.second)
            }
        }
    }

    @Test
    fun keyDetectorHandlesDetunedHarmonicRichSignal() {
        val result = AudioAnalyzer.detectKey(chordProgression(minor = false, tuningCents = 18.0, rootPitchClass = 7, harmonics = true))
        assertEquals("Expected G major but detected $result", 7L, result.first.toLong())
        assertTrue("Expected major mode but detected $result", result.second)
    }

    private fun chordProgression(
        minor: Boolean,
        tuningCents: Double,
        rootPitchClass: Int = if (minor) 9 else 0,
        harmonics: Boolean = false
    ): FloatArray {
        val sampleRate = 11025
        val secondsPerChord = 3
        val samples = FloatArray(sampleRate * secondsPerChord * 4)
        val intervals = if (minor) {
            arrayOf(intArrayOf(0, 3, 7), intArrayOf(5, 8, 0), intArrayOf(7, 11, 2), intArrayOf(0, 3, 7))
        } else {
            arrayOf(intArrayOf(0, 4, 7), intArrayOf(5, 9, 0), intArrayOf(7, 11, 2), intArrayOf(0, 4, 7))
        }
        val chords = intervals.map { chord -> chord.map { (it + rootPitchClass) % 12 }.toIntArray() }.toTypedArray()
        val tuningRatio = 2.0.pow(tuningCents / 1200.0)
        for (sample in samples.indices) {
            val chordIndex = (sample / (sampleRate * secondsPerChord)).coerceAtMost(3)
            val time = sample.toDouble() / sampleRate
            var value = 0.0
            for (semitone in chords[chordIndex]) {
                val midi = 48 + semitone
                val fundamental = 440.0 * 2.0.pow((midi - 69) / 12.0) * tuningRatio
                value += sin(2.0 * PI * fundamental * time)
                if (harmonics) {
                    value += 0.35 * sin(2.0 * PI * fundamental * 2.0 * time)
                    value += 0.15 * sin(2.0 * PI * fundamental * 3.0 * time)
                }
            }
            samples[sample] = (value * 0.12).toFloat()
        }
        return samples
    }

    private fun clickTrack(bpm: Int, seconds: Int): FloatArray {
        val sampleRate = 11025
        val samples = FloatArray(sampleRate * seconds)
        val interval = sampleRate * 60.0 / bpm
        var beat = 0
        while (beat * interval < samples.size) {
            val start = (beat * interval).toInt()
            for (i in 0 until minOf(sampleRate / 10, samples.size - start)) {
                samples[start + i] = (0.9 * kotlin.math.exp(-i / (sampleRate * 0.025))).toFloat()
            }
            beat++
        }
        return samples
    }
}

class BackupArtworkExtensionTest {
    @Test
    fun mimeTypeDeterminesBackupExtension() {
        assertEquals("jpg", backupArtworkExtension("cover.png", "image/jpeg"))
        assertEquals("png", backupArtworkExtension("cover.jpg", "image/png"))
        assertEquals("webp", backupArtworkExtension("cover.webp", "image/webp"))
        assertEquals("gif", backupArtworkExtension("cover.gif", "image/gif"))
    }

    @Test
    fun displayNameProvidesFallbackWhenMimeTypeIsUnavailable() {
        assertEquals("jpeg", backupArtworkExtension("Cover.JPEG", null))
        assertEquals("png", backupArtworkExtension("artwork.png", "application/octet-stream"))
        assertEquals("gif", backupArtworkExtension("animation.gif", "application/octet-stream"))
    }

    @Test
    fun unknownArtworkTypeUsesNeutralExtension() {
        assertEquals("img", backupArtworkExtension("cover.avif", "image/avif"))
        assertEquals("img", backupArtworkExtension(null, null))
        assertEquals("img", backupArtworkExtension("cover", null))
    }
}

class ProjectIdentityMigrationTest {
    @Test
    fun legacyProjectSongAndDemoReceiveStableIds() {
        val legacyJson = """[{
            "name":"Album","genre":"R&B","concept":"Night drive",
            "songs":[{
                "name":"Track 1",
                "demos":[{"name":"First demo","uri":"content://audio/1"}]
            }]
        }]"""

        val parsed = parseProjects(legacyJson)
        assertEquals(1, parsed.size)
        val project = parsed.single()
        val song = project.songs.single()
        val demo = song.demos.single()

        assertTrue(project.id.isNotBlank())
        assertTrue(song.id.isNotBlank())
        assertTrue(demo.id.isNotBlank())

        val restored = parseProjects(serializeProjects(parsed))
        assertEquals(project.id, restored.single().id)
        assertEquals(song.id, restored.single().songs.single().id)
        assertEquals(demo.id, restored.single().songs.single().demos.single().id)
    }

    @Test
    fun duplicateNamesStillReceiveDistinctIds() {
        val json = """[
            {"name":"Same","genre":"","concept":"","songs":[{"name":"Verse"}]},
            {"name":"Same","genre":"","concept":"","songs":[{"name":"Verse"}]}
        ]"""

        val projects = parseProjects(json)
        assertEquals(2, projects.map { it.id }.distinct().size)
        assertEquals(2, projects.flatMap { it.songs }.map { it.id }.distinct().size)
    }

    @Test
    fun duplicateImportedIdsAreRegeneratedWithinEachEntityType() {
        val json = """[
            {
                "id":"same-project","name":"One","genre":"","concept":"",
                "songs":[
                    {"id":"same-song","name":"Verse","demos":[
                        {"id":"same-demo","name":"Demo A","uri":"content://audio/1"},
                        {"id":"same-demo","name":"Demo B","uri":"content://audio/2"}
                    ]},
                    {"id":"same-song","name":"Chorus"}
                ]
            },
            {
                "id":"same-project","name":"Two","genre":"","concept":"",
                "songs":[{"id":"same-song","name":"Bridge","demos":[
                    {"id":"same-demo","name":"Demo C","uri":"content://audio/3"}
                ]}]
            }
        ]"""

        val projects = parseProjects(json)
        assertEquals(projects.size, projects.map { it.id }.distinct().size)
        val songs = projects.flatMap { it.songs }
        assertEquals(songs.size, songs.map { it.id }.distinct().size)
        val demos = songs.flatMap { it.demos }
        assertEquals(demos.size, demos.map { it.id }.distinct().size)

        val roundTrip = parseProjects(serializeProjects(projects))
        assertEquals(projects.map { it.id }, roundTrip.map { it.id })
        assertEquals(songs.map { it.id }, roundTrip.flatMap { it.songs }.map { it.id })
        assertEquals(demos.map { it.id }, roundTrip.flatMap { it.songs }.flatMap { it.demos }.map { it.id })
    }

    @Test
    fun stableIdNormalizationPreservesUnknownFieldsAndLegacyAudio() {
        val legacyJson = """[{
            "name":"Old project","genre":"","concept":"","futureField":"keep-me",
            "songs":[{"name":"Old song","audio":"content://audio/legacy","futureSongField":42}]
        }]"""

        val normalized = ensureStableProjectIds(legacyJson)
        val root = org.json.JSONArray(normalized)
        val project = root.getJSONObject(0)
        val song = project.getJSONArray("songs").getJSONObject(0)
        val demo = song.getJSONArray("demos").getJSONObject(0)

        assertEquals("keep-me", project.getString("futureField"))
        assertEquals(42, song.getInt("futureSongField"))
        assertTrue(project.getString("id").isNotBlank())
        assertTrue(song.getString("id").isNotBlank())
        assertTrue(demo.getString("id").isNotBlank())
        assertEquals("content://audio/legacy", demo.getString("uri"))

        val parsed = parseProjects(normalized)
        val normalizedAgain = ensureStableProjectIds(normalized)
        val parsedAgain = parseProjects(normalizedAgain)
        assertEquals(parsed.single().id, parsedAgain.single().id)
        assertEquals(parsed.single().songs.single().id, parsedAgain.single().songs.single().id)
        assertEquals(parsed.single().songs.single().demos.single().id,
            parsedAgain.single().songs.single().demos.single().id)
    }

    @Test
    fun normalizationReplacesNullAndDuplicateIdsAndKeepsThemStable() {
        val json = """[
            {
                "id":null,"name":"One","genre":"","concept":"",
                "songs":[
                    {"id":null,"name":"Verse","demos":[
                        {"id":null,"name":"Demo A","uri":"content://audio/1"},
                        {"id":"duplicate-demo","name":"Demo B","uri":"content://audio/2"}
                    ]},
                    {"id":"duplicate-song","name":"Chorus"}
                ]
            },
            {
                "id":"project-one","name":"Two","genre":"","concept":"",
                "songs":[
                    {"id":"duplicate-song","name":"Bridge","demos":[
                        {"id":"duplicate-demo","name":"Demo C","uri":"content://audio/3"}
                    ]}
                ]
            }
        ]"""

        val normalized = ensureStableProjectIds(json)
        val projects = parseProjects(normalized)
        val songs = projects.flatMap { it.songs }
        val demos = songs.flatMap { it.demos }

        assertEquals(projects.size, projects.map { it.id }.distinct().size)
        assertEquals(songs.size, songs.map { it.id }.distinct().size)
        assertEquals(demos.size, demos.map { it.id }.distinct().size)
        assertTrue(projects.all { it.id.isNotBlank() && it.id != "null" })
        assertTrue(songs.all { it.id.isNotBlank() && it.id != "null" })
        assertTrue(demos.all { it.id.isNotBlank() && it.id != "null" })

        val normalizedAgain = parseProjects(ensureStableProjectIds(normalized))
        assertEquals(projects.map { it.id }, normalizedAgain.map { it.id })
        assertEquals(songs.map { it.id }, normalizedAgain.flatMap { it.songs }.map { it.id })
        assertEquals(demos.map { it.id }, normalizedAgain.flatMap { it.songs }.flatMap { it.demos }.map { it.id })
    }

    @Test
    fun existingIdsArePreservedWhenParsingAndSerializing() {
        val json = """[{
            "id":"project-1","name":"Album","genre":"","concept":"",
            "songs":[{
                "id":"song-1","name":"Track",
                "demos":[{"id":"demo-1","name":"Demo","uri":"content://audio/1"}]
            }]
        }]"""

        val project = parseProjects(json).single()
        assertEquals("project-1", project.id)
        assertEquals("song-1", project.songs.single().id)
        assertEquals("demo-1", project.songs.single().demos.single().id)
        val roundTrip = parseProjects(serializeProjects(listOf(project))).single()
        assertEquals("project-1", roundTrip.id)
        assertEquals("song-1", roundTrip.songs.single().id)
        assertEquals("demo-1", roundTrip.songs.single().demos.single().id)
    }
}

