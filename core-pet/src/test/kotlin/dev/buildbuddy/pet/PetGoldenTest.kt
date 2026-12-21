package dev.buildbuddy.pet

import dev.buildbuddy.pet.dragon.Dragon
import dev.buildbuddy.pet.dragon.DragonStyle
import dev.buildbuddy.pet.dragon.drawDragon
import dev.buildbuddy.pet.home.HomeBolt
import dev.buildbuddy.pet.home.HomeOptions
import dev.buildbuddy.pet.home.HomeType
import dev.buildbuddy.pet.home.drawHomeAt
import dev.buildbuddy.pet.quadruped.LookVector
import dev.buildbuddy.pet.quadruped.QuadOptions
import dev.buildbuddy.pet.quadruped.QuadPose
import dev.buildbuddy.pet.quadruped.QuadSpecies
import dev.buildbuddy.pet.quadruped.TailMood
import dev.buildbuddy.pet.quadruped.drawQuad
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Guards the look of the port.
 *
 * Every figure is drawn onto a [RecordingCanvas] and reduced to one line: how many operations it
 * took, how many were fills, strokes or clips, the box everything landed in, and a digest of the
 * whole call sequence. A changed constant, a dropped shape or a transform that drifts all move
 * that line.
 *
 * Run with `-Dbuildbuddy.updateGolden=true` to rewrite the file after a deliberate change, and
 * read the diff before committing it.
 */
class PetGoldenTest {

    private val goldenFile = File("src/test/resources/golden/pets.txt")

    @Test
    fun `every figure matches the golden record`() {
        val actual = LinkedHashMap<String, String>()
        figures().forEach { (name, draw) ->
            val canvas = RecordingCanvas(600.0, 420.0)
            draw(canvas)
            actual[name] = canvas.summary()
        }

        if (System.getProperty("buildbuddy.updateGolden") == "true") {
            goldenFile.parentFile.mkdirs()
            goldenFile.writeText(
                actual.entries.joinToString("\n", postfix = "\n") { "${it.key} = ${it.value}" },
            )
            println("golden file rewritten: ${goldenFile.absolutePath}")
            return
        }

        assertTrue(goldenFile.isFile) {
            "No golden file. Run the test with -Dbuildbuddy.updateGolden=true to create it."
        }
        val expected = goldenFile.readLines()
            .filter { it.isNotBlank() }
            .associate { line ->
                val i = line.indexOf(" = ")
                line.substring(0, i) to line.substring(i + 3)
            }

        assertEquals(expected.keys, actual.keys, "the set of golden figures changed")
        expected.forEach { (name, line) ->
            assertEquals(line, actual[name], "figure '$name' no longer draws the same")
        }
    }

    @Test
    fun `drawing leaves the canvas state balanced`() {
        figures().forEach { (name, draw) ->
            val canvas = RecordingCanvas(600.0, 420.0)
            draw(canvas)
            val saves = canvas.ops.count { it == "save" }
            val restores = canvas.ops.count { it == "restore" }
            assertEquals(saves, restores, "unbalanced save/restore in '$name'")
            assertEquals(1.0, canvas.globalAlpha, 1e-9, "'$name' left globalAlpha changed")
        }
    }

    @Test
    fun `every figure draws something inside its canvas`() {
        figures().forEach { (name, draw) ->
            val canvas = RecordingCanvas(600.0, 420.0)
            draw(canvas)
            assertTrue(canvas.fills > 0, "'$name' filled nothing")
            val b = canvas.bounds()
            assertTrue(b[2] > b[0] && b[3] > b[1], "'$name' has an empty bounding box")
        }
    }

    private fun figures(): List<Pair<String, (PetCanvas) -> Unit>> = buildList {
        val options = QuadOptions(
            t = 1.25,
            phase = 2.0,
            mood = TailMood.NEUTRAL,
            look = LookVector(0.3, -0.2),
        )
        listOf(
            "cat" to QuadSpecies.CAT,
            "dog" to QuadSpecies.DOG,
            "panda" to QuadSpecies.PANDA,
        ).forEach { (label, species) ->
            QuadPose.values().forEach { pose ->
                add("quad.$label.${pose.name.lowercase()}" to { c: PetCanvas ->
                    c.drawQuad(species, 300.0, 340.0, 70.0, 1.0, pose, options)
                })
            }
        }
        add("quad.cat.sick" to { c: PetCanvas ->
            c.drawQuad(
                QuadSpecies.CAT, 300.0, 340.0, 70.0, 1.0, QuadPose.STAND,
                options.copy(sick = true, sad = true),
            )
        })
        add("quad.panda.sick" to { c: PetCanvas ->
            c.drawQuad(
                QuadSpecies.PANDA, 300.0, 340.0, 70.0, 1.0, QuadPose.STAND,
                options.copy(sick = true),
            )
        })
        add("quad.dog.sad" to { c: PetCanvas ->
            c.drawQuad(
                QuadSpecies.DOG, 300.0, 340.0, 70.0, -1.0, QuadPose.SIT,
                options.copy(sad = true, eyes = 0.7),
            )
        })
        add("quad.panda.baby" to { c: PetCanvas ->
            c.drawQuad(
                QuadSpecies.PANDA, 300.0, 340.0, 50.0, 1.0, QuadPose.SIT,
                options.copy(headScale = 1.3),
            )
        })
        add("quad.cat.grooming" to { c: PetCanvas ->
            c.drawQuad(
                QuadSpecies.CAT, 300.0, 340.0, 70.0, 1.0, QuadPose.SIT,
                options.copy(groom = 0.8),
            )
        })

        HomeType.values().forEach { type ->
            add("home.${type.name.lowercase()}" to { c: PetCanvas ->
                c.drawHomeAt(
                    type,
                    300.0,
                    400.0,
                    150.0,
                    HomeOptions(
                        lit = true,
                        name = "Biscuit",
                        t = 1.25,
                        bolt = HomeBolt(
                            0.1,
                            listOf(
                                doubleArrayOf(0.0, -0.06),
                                doubleArrayOf(0.03, 0.01),
                                doubleArrayOf(-0.02, 0.08),
                            ),
                        ),
                    ),
                )
            })
        }

        add("dragon.roaming" to { c: PetCanvas -> c.drawDragon(seededDragon(steps = 120)) })
        add("dragon.egg" to { c: PetCanvas ->
            val world = PetWorld(600.0, 420.0, r = 14.0, sp = 7.0)
            val d = Dragon(world, DragonStyle.STORM, 24, PetRandom.seeded(7), reduceMotion = true)
            d.makeEgg(300.0, 400.0)
            repeat(30) { d.update(1.0 / 60) }
            c.drawDragon(d)
        })
        add("dragon.crimson" to { c: PetCanvas ->
            c.drawDragon(seededDragon(steps = 90, style = DragonStyle.CRIMSON))
        })
    }

    private fun seededDragon(steps: Int, style: DragonStyle = DragonStyle.STORM): Dragon {
        val world = PetWorld(600.0, 420.0, r = 14.0, sp = 7.0)
        val d = Dragon(world, style, 24, PetRandom.seeded(42), reduceMotion = true)
        d.place(300.0, 200.0, 0.0)
        repeat(steps) { d.update(1.0 / 60) }
        return d
    }
}
