package com.bluup.manifestation.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ParticleEngine.class)
public interface ParticleEngineInvoker {
    @Invoker("makeParticle")
    Particle manifestation$makeParticle(
        ParticleOptions options, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed
    );
}
