package com.example.examplemod.mixin;

import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

@Mixin(Player.class)
public abstract class ElytraMixin {

    private static final int FALL_FLYING_FLAG_INDEX = 7;
    private static final double GRAVITY = 0.08D;

    // Lookup tables
    private static final int TABLE_SIZE = 3600;
    private static final double DEGREE_STEP = 0.1;
    private static final double[] SIN_TABLE = new double[TABLE_SIZE];
    private static final double[] COS_TABLE = new double[TABLE_SIZE];

    static {
        for (int i = 0; i < TABLE_SIZE; i++) {
            double rad = Math.toRadians(i * DEGREE_STEP);
            SIN_TABLE[i] = Math.sin(rad);
            COS_TABLE[i] = Math.cos(rad);
        }
    }

    private static double fastSin(double radians) {
        double degrees = Math.toDegrees(radians) % 360.0;
        if (degrees < 0) degrees += 360.0;
        double idx = degrees / DEGREE_STEP;
        int low = (int) Math.floor(idx) % TABLE_SIZE;
        int high = (low + 1) % TABLE_SIZE;
        double frac = idx - low;
        return Math.fma(SIN_TABLE[low], 1.0 - frac, SIN_TABLE[high] * frac);
    }

    private static double fastCos(double radians) {
        double degrees = Math.toDegrees(radians) % 360.0;
        if (degrees < 0) degrees += 360.0;
        double idx = degrees / DEGREE_STEP;
        int low = (int) Math.floor(idx) % TABLE_SIZE;
        int high = (low + 1) % TABLE_SIZE;
        double frac = idx - low;
        return Math.fma(COS_TABLE[low], 1.0 - frac, COS_TABLE[high] * frac);
    }

    // Reflection for private methods
    private static final AtomicReference<Method> SET_FLAG_CACHE = new AtomicReference<>(null);
    private static final AtomicReference<Method> GET_FALL_SOUND_CACHE = new AtomicReference<>(null);

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        while (cls != null) {
            try {
                Method m = cls.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                cls = cls.getSuperclass();
            }
        }
        return null;
    }

    private void setFlag(Player player, int index, boolean value) {
        try {
            Method m = SET_FLAG_CACHE.get();
            if (m == null) {
                m = findMethod(player.getClass(), "setFlag", int.class, boolean.class);
                if (m != null) SET_FLAG_CACHE.compareAndSet(null, m);
            }
            if (m != null) m.invoke(player, index, value);
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    private SoundEvent getFallSound(Player player, int distance) {
        try {
            Method m = GET_FALL_SOUND_CACHE.get();
            if (m == null) {
                m = findMethod(player.getClass(), "getFallSound", int.class);
                if (m != null) GET_FALL_SOUND_CACHE.compareAndSet(null, m);
            }
            if (m != null) {
                Object r = m.invoke(player, distance);
                if (r instanceof SoundEvent) return (SoundEvent) r;
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
        return null;
    }

    // Field for firework boost timer
    private static Field FIREWORK_BOOST_TIMER_FIELD = null;

    private static void resetFireworkBoost(Player player) {
        try {
            if (FIREWORK_BOOST_TIMER_FIELD == null) {
                FIREWORK_BOOST_TIMER_FIELD = Player.class.getDeclaredField("fireworkBoostTimer"); // adjust mapping if needed
                FIREWORK_BOOST_TIMER_FIELD.setAccessible(true);
            }
            FIREWORK_BOOST_TIMER_FIELD.setInt(player, 0);
        } catch (Exception ignored) {}
    }

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    public void onTravel(Vec3 movementInput, CallbackInfo ci) {
        Player player = (Player) (Object) this;

        // Reset firework boost when flight ends or starts
        if (!player.isFallFlying() || player.isInWater() || player.isInLava()) {
            resetFireworkBoost(player);
            return;
        }

        player.resetFallDistance();

        float pitch = player.getXRot();
        double pitchRad = Math.toRadians(pitch);

        double cosPitch = fastCos(pitchRad);
        double sinPitch = fastSin(pitchRad);
        double l = cosPitch * cosPitch;

        Vec3 velocity = player.getDeltaMovement();
        Vec3 look = player.getLookAngle();
        double horizontalSpeed = Math.hypot(velocity.x, velocity.z);

        double yDelta = GRAVITY * (l * 0.75 - 1.0);
        velocity = velocity.add(0.0, yDelta, 0.0);

        double horizontalVelocity = Math.hypot(velocity.x, velocity.z);

        if (horizontalVelocity > 0.0) {
            if (velocity.y < 0.0) {
                double m = velocity.y * -0.1 * l;
                velocity = velocity.add(
                        look.x * m / horizontalVelocity,
                        m,
                        look.z * m / horizontalVelocity
                );
            }
            if (pitch < 0.0F) {
                double m = horizontalSpeed * -sinPitch * 0.04;
                velocity = velocity.add(
                        -look.x * m / horizontalVelocity,
                        m * 3.2,
                        -look.z * m / horizontalVelocity
                );
            }

            double correctionX = look.x / horizontalVelocity * horizontalSpeed - velocity.x;
            double correctionZ = look.z / horizontalVelocity * horizontalSpeed - velocity.z;
            velocity = velocity.add(correctionX * 0.1, 0.0, correctionZ * 0.1);
        }

        player.setDeltaMovement(velocity.multiply(0.99, 0.98, 0.99));
        player.move(MoverType.SELF, player.getDeltaMovement());

        boolean isClient = player.level().isClientSide();

        if (player.horizontalCollision && !isClient) {
            double m = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
            double n = horizontalSpeed - m;
            float fallDamage = (float) (n * 10.0 - 3.0);

            if (fallDamage > 0.0F) {
                SoundEvent fallSound = getFallSound(player, (int) fallDamage);
                if (fallSound != null) player.playSound(fallSound, 1.0F, 1.0F);
                DamageSources sources = new DamageSources(player.level().registryAccess());
                player.hurt(sources.fall(), fallDamage);
                setFlag(player, FALL_FLYING_FLAG_INDEX, false);
            }
        }

        // Reset boost on ground
        if (player.onGround() && !isClient) {
            setFlag(player, FALL_FLYING_FLAG_INDEX, false);
            resetFireworkBoost(player);
        }

        ci.cancel();
    }
}
