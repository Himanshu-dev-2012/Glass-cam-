package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.GcamConfig
import com.example.data.GcamDatabase
import com.example.data.GcamRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GcamRepositoryTest {

  private lateinit var db: GcamDatabase
  private lateinit var repository: GcamRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, GcamDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = GcamRepository(db)
  }

  @After
  fun tearDown() {
    db.close()
  }

  private fun validJson() = """
    {
      "name": "LMC Cinematic V3",
      "description": "Cinema warm grading profile.",
      "model": "Sony IMX989",
      "colorProfile": "Cinematic Soft",
      "iso": 200,
      "exposureTime": "1/125s",
      "sharpness": 1.25,
      "noiseReduction": 1.35,
      "saturationMultiplier": 1.15,
      "contrastMultiplier": 1.0,
      "hdrFrames": 16
    }
  """.trimIndent()

  @Test
  fun `parseConfig accepts a valid profile`() {
    val config = repository.parseConfig(validJson())
    assertEquals("LMC Cinematic V3", config.name)
    assertEquals(200, config.iso)
    assertEquals(16, config.hdrFrames)
    assertEquals(1.25f, config.sharpness, 0.001f)
    assertTrue(!config.isPreset)
  }

  @Test
  fun `parseConfig applies defaults for missing optional fields`() {
    val config = repository.parseConfig("""{"name": "Minimal"}""")
    assertEquals("Minimal", config.name)
    assertEquals(0, config.iso) // Auto
    assertEquals(12, config.hdrFrames)
    assertEquals(1.0f, config.focusDistance, 0.001f)
  }

  @Test
  fun `parseConfig rejects blank name`() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "   "}""")
    }
  }

  @Test
  fun `parseConfig rejects out-of-range iso`() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "iso": -5}""")
    }
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "iso": 99999}""")
    }
  }

  @Test
  fun `parseConfig rejects focusDistance outside slider range`() {
    // Regression test: this used to be stored and then crash the Manual
    // screen's Slider (range 0f..1f).
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "focusDistance": 2.0}""")
    }
  }

  @Test
  fun `parseConfig rejects out-of-range multipliers`() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "sharpness": 99.0}""")
    }
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "saturationMultiplier": 0.0}""")
    }
  }

  @Test
  fun `parseConfig rejects zero and excessive hdr frame counts`() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "hdrFrames": 0}""")
    }
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("""{"name": "X", "hdrFrames": 10000}""")
    }
  }

  @Test
  fun `parseConfig rejects malformed json with a clear error`() {
    val error = assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig("{not json")
    }
    assertTrue(error.message!!.contains("Not valid JSON"))
  }

  @Test
  fun `parseConfig rejects oversized input`() {
    val huge = "{\"name\":\"X\",\"description\":\"" + "a".repeat(70 * 1024) + "\"}"
    assertThrows(IllegalArgumentException::class.java) {
      repository.parseConfig(huge)
    }
  }

  @Test
  fun `export then parse round-trips`() {
    val original = repository.parseConfig(validJson())
    val roundTripped = repository.parseConfig(repository.exportConfig(original))
    assertEquals(original.name, roundTripped.name)
    assertEquals(original.iso, roundTripped.iso)
    assertEquals(original.hdrFrames, roundTripped.hdrFrames)
    assertEquals(original.sharpness, roundTripped.sharpness, 0.001f)
    assertEquals(original.saturationMultiplier, roundTripped.saturationMultiplier, 0.001f)
  }

  @Test
  fun `ensurePresets is idempotent and restores missing presets`() = runBlocking {
    repository.ensurePresets()
    repository.ensurePresets()
    val afterTwoRuns = repository.getAllOnce()
    assertEquals(GcamRepository.presets.size, afterTwoRuns.size)
    assertTrue(afterTwoRuns.all { it.isPreset })

    // Simulate an interrupted/partial state: delete one preset directly.
    db.gcamConfigDao().deleteConfig(afterTwoRuns.first())
    repository.ensurePresets()
    val restored = repository.getAllOnce()
    assertEquals(GcamRepository.presets.size, restored.size)
    assertNotNull(repository.findByName(afterTwoRuns.first().name))
  }

  @Test
  fun `insertIfAbsent dedupes by case-insensitive name`() = runBlocking {
    val config = GcamConfig(name = "My Profile", description = "d")
    val first = repository.insertIfAbsent(config)
    val second = repository.insertIfAbsent(config.copy(name = "my profile"))
    assertEquals(first.id, second.id)
    assertEquals(1, repository.getAllOnce().count { it.name.equals("my profile", true) })
  }
}
