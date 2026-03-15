package com.example.examplemod.benchmark;

import net.minecraft.world.phys.Vec3;

public class ElytraBenchmark {

    private static final int ITERATIONS = 1_000_000;

    public static void main(String[] args) {

        Vec3 velocity = new Vec3(0, 0, 1);
        float pitch = -30f;

        // Precompute trig (pitch never changes in benchmark)
        double pitchRad = pitch * 0.017453292519943295;
        double sinPitch = Math.sin(pitchRad);
        double cosPitch = Math.cos(pitchRad);
        double cosSq = cosPitch * cosPitch;

        // JVM warmup
        for (int i = 0; i < 10_000_000; i++) {
            travelVanilla(velocity, pitch);
            travelUltra(velocity, sinPitch, cosPitch, cosSq);
        }

        // Benchmark vanilla
        long startVanilla = System.nanoTime();
        Vec3 vVanilla = velocity;

        for (int i = 0; i < ITERATIONS; i++) {
            vVanilla = travelVanilla(vVanilla, pitch);
        }

        long endVanilla = System.nanoTime();

        System.out.println(
                "Vanilla Elytra travel: " +
                        ((endVanilla - startVanilla) / 1_000_000.0) + " ms"
        );

        // Benchmark optimized
        long startOpt = System.nanoTime();
        Vec3 vOpt = velocity;

        for (int i = 0; i < ITERATIONS; i++) {
            vOpt = travelUltra(vOpt, sinPitch, cosPitch, cosSq);
        }

        long endOpt = System.nanoTime();

        System.out.println(
                "Optimized Elytra travel: " +
                        ((endOpt - startOpt) / 1_000_000.0) + " ms"
        );
    }

    // Vanilla Elytra physics
    private static Vec3 travelVanilla(Vec3 velocity, float pitch) {

        final double GRAVITY = 0.08;

        double cosPitch = Math.cos(Math.toRadians(pitch));
        double sinPitch = Math.sin(Math.toRadians(pitch));
        double l = cosPitch * cosPitch;

        double horizontalSpeed = Math.hypot(velocity.x, velocity.z);
        double yDelta = GRAVITY * (l * 0.75 - 1.0);

        Vec3 newVelocity = velocity.add(0.0, yDelta, 0.0);

        double horizontalVelocity =
                Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);

        if (horizontalVelocity > 0) {

            if (newVelocity.y < 0) {
                double m = newVelocity.y * -0.1 * l;
                newVelocity = newVelocity.add(-m * sinPitch, m, m * cosPitch);
            }

            if (pitch < 0) {
                double m = horizontalSpeed * -sinPitch * 0.04;
                newVelocity = newVelocity.add(-m, m * 3.2, -m);
            }

            double correctionX =
                    cosPitch / horizontalVelocity * horizontalSpeed - newVelocity.x;

            double correctionZ =
                    sinPitch / horizontalVelocity * horizontalSpeed - newVelocity.z;

            newVelocity = newVelocity.add(correctionX * 0.1, 0.0, correctionZ * 0.1);
        }

        return newVelocity;
    }

    // Highly optimized Elytra physics
    private static Vec3 travelUltra(
            Vec3 velocity,
            double sinPitch,
            double cosPitch,
            double cosSq
    ) {

        final double GRAVITY = 0.08;

        double vx = velocity.x;
        double vy = velocity.y;
        double vz = velocity.z;

        double horizSq = vx * vx + vz * vz;

        vy += GRAVITY * (cosSq * 0.75 - 1.0);

        if (horizSq > 0.0) {

            double invHoriz = fastInvSqrt(horizSq);
            double horiz = horizSq * invHoriz;

            if (vy < 0.0) {
                double m = vy * -0.1 * cosSq;
                vx -= m * sinPitch;
                vy += m;
                vz += m * cosPitch;
            }

            if (sinPitch < 0.0) {
                double m = horiz * -sinPitch * 0.04;
                vx -= m;
                vy += m * 3.2;
                vz -= m;
            }

            double targetX = cosPitch * horiz;
            double targetZ = sinPitch * horiz;

            vx += (targetX - vx) * 0.1;
            vz += (targetZ - vz) * 0.1;
        }

        return new Vec3(vx, vy, vz);
    }

    // Fast inverse square root
    private static double fastInvSqrt(double x) {

        double xhalf = 0.5d * x;

        long i = Double.doubleToRawLongBits(x);
        i = 0x5fe6ec85e7de30daL - (i >> 1);

        x = Double.longBitsToDouble(i);

        x *= (1.5d - xhalf * x * x);

        return x;
    }
}