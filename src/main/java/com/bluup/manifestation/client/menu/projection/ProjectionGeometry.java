package com.bluup.manifestation.client.menu.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

record ProjectionGeometry(BlockPos pos, Direction facing, Vec3 center, Vec3 normal, Vec3 right) {

    static final double SIZE = 3.0;
    static final double HALF = SIZE / 2.0;
    private static final double LIFT = 0.1;

    static ProjectionGeometry of(BlockPos pos, Direction facing) {
        Direction horizontal = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        return new ProjectionGeometry(
            pos.immutable(),
            horizontal,
            centerOf(pos),
            Vec3.atLowerCornerOf(horizontal.getNormal()),
            Vec3.atLowerCornerOf(horizontal.getCounterClockWise().getNormal())
        );
    }

    static Vec3 centerOf(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0 + LIFT + HALF, pos.getZ() + 0.5);
    }

    @Nullable
    Hit intersect(Vec3 origin, Vec3 direction, double maxDistance, int canvasSize) {
        double facingDot = direction.dot(normal);
        if (facingDot > -1.0e-4) {
            return null;
        }
        double distance = center.subtract(origin).dot(normal) / facingDot;
        if (distance <= 0.0 || distance > maxDistance) {
            return null;
        }
        Vec3 point = origin.add(direction.scale(distance));
        Vec3 local = point.subtract(center);
        double u = local.dot(right) / SIZE + 0.5;
        double v = 0.5 - local.y / SIZE;
        return new Hit(u * canvasSize, v * canvasSize, distance, point);
    }

    AABB bounds() {
        Vec3 span = right.scale(HALF).add(0.0, HALF, 0.0);
        Vec3 depth = normal.scale(0.05);
        Vec3 a = center.subtract(span).subtract(depth);
        Vec3 b = center.add(span).add(depth);
        return new AABB(a, b);
    }

    record Hit(double x, double y, double distance, Vec3 point) {
    }
}
