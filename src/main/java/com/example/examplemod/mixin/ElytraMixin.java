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
    private static final int TABLE_SIZE =  3600;
    //private static final double DEGREE_STEP = 0.1;
    private static final double[] SIN_TABLE = new double[TABLE_SIZE];
    private static final double[] COS_TABLE = new double[TABLE_SIZE];

    static {
        for (int i = 0; i < TABLE_SIZE; i++) {
            double rad = i * (2*Math.PI / TABLE_SIZE);
            SIN_TABLE[i] = Math.sin(rad);
            COS_TABLE[i] = Math.cos(rad);
        }
    }

    private static double fastSin(double rad) {
        int idx = (int)(rad / (2*Math.PI) * TABLE_SIZE) & (TABLE_SIZE-1);
        return SIN_TABLE[idx];
    }

    private static double fastCos(double rad) {
        int idx = (int)(rad / (2*Math.PI) * TABLE_SIZE) & (TABLE_SIZE-1);
        return COS_TABLE[idx];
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


    double vx, vy, vz;
    double horizontalSpeed;
    float pitch;
    double pitchRad;
    double cosPitch, sinPitch, l;
    double m;
    double correctionX, correctionZ;

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    public void onTravel(Vec3 movementInput, CallbackInfo ci) {
        Player player = (Player) (Object) this;

        // Reset firework boost when flight ends or starts
        if (!player.isFallFlying() || player.isInWater() || player.isInLava()) {
            resetFireworkBoost(player);
            return;
        }

        player.resetFallDistance();

        pitch = player.getXRot();
        pitchRad = Math.toRadians(pitch);

        cosPitch = fastCos(pitchRad);
       sinPitch = fastSin(pitchRad);
        l = cosPitch * cosPitch;

        Vec3 velocity = player.getDeltaMovement();
        Vec3 look = player.getLookAngle();

        vx = velocity.x;
        vy = velocity.y + GRAVITY*(l*0.75-1.0);
        vz = velocity.z;

        horizontalSpeed = Math.sqrt(vx * vx + vz * vz);

        if (horizontalSpeed > 0.0001) {
            if (vy < 0.0) {
               m = vy * -0.1 * l;
                vx += look.x * m / horizontalSpeed;
                vy += m;
                vz += look.z * m / horizontalSpeed;
            }
            if (pitch < 0.0F) {
                m = horizontalSpeed * -sinPitch * 0.04;
                vx += -look.x*m/horizontalSpeed;
                vy += m*3.2;
                vz += -look.z*m/horizontalSpeed;

            }

            correctionX = look.x - vx;
            correctionZ = look.z- vz;
            vx += correctionX*0.1;
            vz += correctionZ*0.1;
        }


        player.setDeltaMovement(vx*0.99, vy*0.98, vz*0.99);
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
