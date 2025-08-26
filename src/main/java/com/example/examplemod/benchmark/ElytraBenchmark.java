package com.example.examplemod.benchmark;
import net.minecraft.world.phys.Vec3;

public class ElytraBenchmark {

    private static final int ITERATIONS = 10_0;

    public static void main(String[] args) {
        Vec3 velocity = new Vec3(0, 0, 1); // initial movement
        float pitch = -30f; // example pitch

        // Warm up JVM
        for (int i = 0; i < 10_000; i++) {
            travelVanilla(velocity, pitch);
            travelOptimized(velocity, pitch);
        }

        // Benchmark vanilla
        long startVanilla = System.nanoTime();
        Vec3 vVanilla = velocity;
        for (int i = 0; i < ITERATIONS; i++) {
            vVanilla = travelVanilla(vVanilla, pitch);
        }
        long endVanilla = System.nanoTime();
        System.out.println("Vanilla Elytra travel: " + ((endVanilla - startVanilla) / 1_000_000.0) + " ms");

        // Benchmark optimized
        long startOpt = System.nanoTime();
        Vec3 vOpt = velocity;
        for (int i = 0; i < ITERATIONS; i++) {
            vOpt = travelOptimized(vOpt, pitch);
        }
        long endOpt = System.nanoTime();
        System.out.println("Optimized Elytra travel: " + ((endOpt - startOpt) / 1_000_000.0) + " ms");
    }

    // Vanilla Elytra physics
    private static Vec3 travelVanilla(Vec3 velocity, float pitch) {
        final double GRAVITY = 0.08;
        final double cosPitch = Math.cos(Math.toRadians(pitch));
        final double sinPitch = Math.sin(Math.toRadians(pitch));
        final double l = cosPitch * cosPitch;

        double horizontalSpeed = Math.hypot(velocity.x, velocity.z);
        double yDelta = GRAVITY * (l * 0.75 - 1.0);
        Vec3 newVelocity = velocity.add(0.0, yDelta, 0.0);
        double horizontalVelocity = Math.hypot(newVelocity.x, newVelocity.z);

        if (horizontalVelocity > 0) {
            if (newVelocity.y < 0) {
                double m = newVelocity.y * -0.1 * l;
                newVelocity = newVelocity.add(-m * sinPitch, m, m * cosPitch);
            }
            if (pitch < 0) {
                double m = horizontalSpeed * -sinPitch * 0.04;
                newVelocity = newVelocity.add(-m, m * 3.2, -m);
            }
            double correctionX = cosPitch / horizontalVelocity * horizontalSpeed - newVelocity.x;
            double correctionZ = sinPitch / horizontalVelocity * horizontalSpeed - newVelocity.z;
            newVelocity = newVelocity.add(correctionX * 0.1, 0.0, correctionZ * 0.1);
        }

        return newVelocity;
    }

    // Optimized Elytra physics using lookup tables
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

    private static Vec3 travelOptimized(Vec3 velocity, float pitch) {
        final double GRAVITY = 0.08;
        final double pitchRad = Math.toRadians(pitch);
        final double cosPitch = fastCos(pitchRad);
        final double sinPitch = fastSin(pitchRad);
        final double l = cosPitch * cosPitch;

        double horizontalSpeed = Math.hypot(velocity.x, velocity.z);
        double yDelta = GRAVITY * (l * 0.75 - 1.0);
        Vec3 newVelocity = velocity.add(0.0, yDelta, 0.0);
        double horizontalVelocity = Math.hypot(newVelocity.x, newVelocity.z);

        if (horizontalVelocity > 0) {
            if (newVelocity.y < 0) {
                double m = newVelocity.y * -0.1 * l;
                newVelocity = newVelocity.add(-m * sinPitch, m, m * cosPitch);
            }
            if (pitch < 0) {
                double m = horizontalSpeed * -sinPitch * 0.04;
                newVelocity = newVelocity.add(-m, m * 3.2, -m);
            }
            double correctionX = cosPitch / horizontalVelocity * horizontalSpeed - newVelocity.x;
            double correctionZ = sinPitch / horizontalVelocity * horizontalSpeed - newVelocity.z;
            newVelocity = newVelocity.add(correctionX * 0.1, 0.0, correctionZ * 0.1);
        }

        return newVelocity;
    }
}