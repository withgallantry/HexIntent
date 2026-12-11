package com.bluup.manifestation.server

import net.minecraft.world.item.ItemStack

object CharmItemInterop {
    @JvmStatic
    fun isCharmedStack(stack: ItemStack): Boolean {
        return KotlinNbtCompat.contains(stack, "charmed")
    }
}
