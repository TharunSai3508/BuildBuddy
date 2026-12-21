package dev.buildbuddy.petlab

import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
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

/** One drawing, with the name its reference image gets. */
class PetFigure(val name: String, val draw: (PetCanvas) -> Unit)

/**
 * Every figure worth looking at, in one list.
 *
 * The same set backs the reference PNGs and the Java2D smoke test, so a pet that cannot be drawn
 * through a real canvas fails a test rather than waiting to be noticed in the IDE.
 */
object PetFigures {

    const val WIDTH = 600.0
    const val HEIGHT = 420.0

    fun all(): List<PetFigure> = buildList {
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
                add(
                    PetFigure("quad.$label.${pose.name.lowercase()}") { c ->
                        c.drawQuadAt(species, pose, options)
                    },
                )
            }
        }
        add(
            PetFigure("quad.cat.sick") { c ->
                c.drawQuadAt(QuadSpecies.CAT, QuadPose.STAND, options.copy(sick = true, sad = true))
            },
        )
        add(
            PetFigure("quad.dog.sad") { c ->
                c.drawQuadAt(QuadSpecies.DOG, QuadPose.SIT, options.copy(sad = true, eyes = 0.7))
            },
        )
        add(
            PetFigure("quad.panda.sick") { c ->
                c.drawQuadAt(QuadSpecies.PANDA, QuadPose.STAND, options.copy(sick = true))
            },
        )
        add(
            PetFigure("quad.panda.baby") { c ->
                c.drawQuadAt(QuadSpecies.PANDA, QuadPose.SIT, options.copy(headScale = 1.3), u = 50.0)
            },
        )
        add(
            PetFigure("quad.cat.grooming") { c ->
                c.drawQuadAt(QuadSpecies.CAT, QuadPose.SIT, options.copy(groom = 0.8))
            },
        )

        HomeType.values().forEach { type ->
            add(
                PetFigure("home.${type.name.lowercase()}") { c ->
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
                },
            )
        }

        DragonStyle.ALL.forEach { style ->
            add(
                PetFigure("dragon.${style.id}") { c ->
                    c.drawDragon(seededDragon(steps = 120, style = style))
                },
            )
        }
        add(
            PetFigure("dragon.egg") { c ->
                val world = PetWorld(WIDTH, HEIGHT, r = 14.0, sp = 7.0)
                val d = Dragon(world, DragonStyle.STORM, 24, PetRandom.seeded(7), reduceMotion = true)
                d.makeEgg(300.0, 400.0)
                repeat(30) { d.update(1.0 / 60) }
                c.drawDragon(d)
            },
        )
        add(
            PetFigure("dragon.legend") { c ->
                val d = seededDragon(steps = 240)
                d.legend = true
                c.drawDragon(d)
            },
        )
    }

    private fun PetCanvas.drawQuadAt(
        species: QuadSpecies,
        pose: QuadPose,
        options: QuadOptions,
        u: Double = 70.0,
    ) = drawQuad(species, 300.0, 340.0, u, 1.0, pose, options)

    private fun seededDragon(steps: Int, style: DragonStyle = DragonStyle.STORM): Dragon {
        val world = PetWorld(WIDTH, HEIGHT, r = 14.0, sp = 7.0)
        val d = Dragon(world, style, 24, PetRandom.seeded(42), reduceMotion = true)
        d.place(300.0, 200.0, 0.0)
        repeat(steps) { d.update(1.0 / 60) }
        return d
    }
}
