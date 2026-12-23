package io.github.vanillaideas.endersent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

public final class EndersentWaveSurface {
    private EndersentWaveSurface() {}

    public static double find(Level level, int x, int z, double originY, BlockPos.MutableBlockPos cursor) {
        int top = Mth.floor(originY + EndersentBalance.SHOCKWAVE_FLOOR_TOLERANCE);
        int bottom = Mth.floor(originY - EndersentBalance.SHOCKWAVE_FLOOR_TOLERANCE) - 1;
        if (!level.hasChunkAt(cursor.set(x, top, z))) {
            return Double.NEGATIVE_INFINITY;
        }
        double surface = Double.NEGATIVE_INFINITY;
        double nearest = EndersentBalance.SHOCKWAVE_FLOOR_TOLERANCE;
        boolean solidAbove = false;
        for (int y = top; y >= bottom; y--) {
            cursor.set(x, y, z);
            var shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
            if (shape.isEmpty()) {
                solidAbove = false;
                continue;
            }

            double height = shape.max(Direction.Axis.Y);
            double floor = y + height;
            double offset = Math.abs(floor - originY);
            if ((!solidAbove || height < 1.0) && offset <= nearest) {
                nearest = offset;
                surface = floor;
            }
            solidAbove = shape.min(Direction.Axis.Y) == 0.0;
        }
        return surface;
    }
}
