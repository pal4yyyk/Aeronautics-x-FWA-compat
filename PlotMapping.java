package dev.aeronauticsfwa.client;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Helpers for going from a block position in a Sable plot to the position of
 * the same block in the world (taking the interpolated contraption pose into
 * account).
 */
public final class PlotMapping {
    private PlotMapping() {
    }

    @Nullable
    public static ClientSubLevel subLevelAt(@Nullable ClientLevel level, BlockPos pos) {
        if (level == null) {
            return null;
        }
        return subLevelAt(SubLevelContainer.getContainer(level), pos);
    }

    @Nullable
    public static ClientSubLevel subLevelAt(@Nullable SubLevelContainer container, BlockPos pos) {
        if (container == null || !container.inBounds(pos)) {
            return null;
        }
        LevelPlot plot = container.getPlot(new ChunkPos(pos));
        if (plot == null) {
            return null;
        }
        SubLevel subLevel = plot.getSubLevel();
        if (!(subLevel instanceof ClientSubLevel clientSubLevel) || clientSubLevel.isRemoved()) {
            return null;
        }
        return clientSubLevel;
    }

    /**
     * Transforms a plot-space position into world space using the same math as
     * Sable's chunked sub-level renderer.
     */
    public static Vector3d toWorld(BlockPos pos, Pose3dc pose, Vector3d dest) {
        return toWorld(pos.getX(), pos.getY(), pos.getZ(), pose, dest);
    }

    public static Vector3d toWorld(double x, double y, double z, Pose3dc pose, Vector3d dest) {
        dest.set(x, y, z).sub(pose.rotationPoint());
        pose.orientation().transform(dest);
        return dest.add(pose.position());
    }

    public static AABB transformBox(AABB box, Pose3dc pose) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        Vector3d point = new Vector3d();
        for (int corner = 0; corner < 8; corner++) {
            double x = (corner & 1) == 0 ? box.minX : box.maxX;
            double y = (corner & 2) == 0 ? box.minY : box.maxY;
            double z = (corner & 4) == 0 ? box.minZ : box.maxZ;
            toWorld(x, y, z, pose, point);
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            minZ = Math.min(minZ, point.z);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
            maxZ = Math.max(maxZ, point.z);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static ClientSubLevelContainer containerAt(@Nullable ClientLevel level) {
        return level == null ? null : SubLevelContainer.getContainer(level);
    }
}
