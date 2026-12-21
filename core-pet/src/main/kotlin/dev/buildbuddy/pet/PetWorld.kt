package dev.buildbuddy.pet

/**
 * The area the pet lives in, shared by the quadruped simulation and the dragon.
 *
 * The host owns this: it resizes it when its window changes and sets [scale] and [floorInset] from
 * where the pet is living. [r] and [sp] are the dragon's body radius and segment spacing; the
 * quadruped uses [scale] and its own species unit instead.
 */
class PetWorld(
    var width: Double = 600.0,
    var height: Double = 400.0,
    var r: Double = 13.0,
    var sp: Double = 6.2,
    var ink: PetColor = PetColor.hex("#E2DFFF"),
    /** 1 inside the IDE, 1.3 on the desktop, exactly as the prototype's `K()`. */
    var scale: Double = 1.0,
    /** How far above the bottom edge the floor sits: 8 in the IDE, 14 on the desktop. */
    var floorInset: Double = 8.0,
    /** Gap between the home and the right edge: 14 in the IDE, 26 on the desktop. */
    var homeRightInset: Double = 14.0,
    /** Gap between the home and the bottom edge: 6 in the IDE, 26 on the desktop. */
    var homeBottomInset: Double = 6.0,
    /** The dragon's body radius before growth is applied: 12 in the IDE, 17 on the desktop. */
    var dragonBaseR: Double = 12.0,
) {
    val floorY: Double get() = height - floorInset
}
