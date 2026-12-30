package dev.anvilcraft.power.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/// Minecraft 原生管线上的解析外壳绘制器。每个渲染上下文持有一个实例，所有 GPU 操作都在渲染线程执行。
public final class RangePipeline implements AutoCloseable {
    private static final int HEADER_BYTES = 4 * 16;
    private static final double ORIGIN_SIZE = 2048.0;
    private static final RenderPipeline CLASSIC = build(null);
    private static final Map<OitStage, RenderPipeline> OIT = new EnumMap<>(OitStage.class);
    private final List<SurfaceCandidates> candidates = new ArrayList<>();
    private @Nullable GpuBuffer storage;
    private ByteBuffer staging = ByteBuffer.allocate(0);
    private int count;
    private int geometryBytes;
    private List<SurfaceBatch> geometry = List.of();
    private @Nullable Vec3 origin;
    private boolean uploaded;

    /// 创建一个惰性分配的绘制器。
    public RangePipeline() {}

    /// 在客户端模组总线预编译普通和改进透明度变体。
    ///
    /// @param event NeoForge 管线注册事件
    public static void register(RegisterRenderPipelinesEvent event) {
        for (var stage : OitStage.values()) {
            OIT.computeIfAbsent(stage, RangePipeline::build);
        }
        event.registerDynamicPipelines((registrar, context) -> registrar.registerOit(RangePipeline::pipeline));
    }

    private static RenderPipeline pipeline(@Nullable OitStage stage) {
        return stage == null ? CLASSIC : OIT.get(stage);
    }

    private static RenderPipeline build(@Nullable OitStage stage) {
        var shader = Identifier.fromNamespaceAndPath("anvilpower", "core/range");
        var data = BindGroupLayout.builder().withUniform("Ranges", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_FLOAT).build();
        var builder = RenderPipeline.builder().withVertexShader(shader).withFragmentShader(shader)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(data).withCull(false).withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        // 只与不透明场景比较深度。近处外壳若写深度，后提交的远端电网即使通过视锥也会完全消失。
        return RenderPipelines.finishDynamicPipeline(builder, shader, true, stage,
            classic -> classic.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)), null, null, null);
    }

    /// 在提交阶段、渲染通道开启前上传本帧所有外壳。空帧清空上一次绘制计数。
    ///
    /// @param frame 从 [PowerRangeRenderer#extractAnalytic] 获得的快照
    /// @param camera 本帧提取的相机状态
    public void prepare(PowerRangeFrame frame, CameraRenderState camera) {
        int surfaceCount = 0;
        for (var batch : frame.surfaces) {
            surfaceCount += batch.ranges().size();
        }
        this.count = surfaceCount;
        if (surfaceCount == 0) {
            this.candidates.clear();
            this.geometry = List.of();
            this.geometryBytes = 0;
            this.origin = null;
            return;
        }
        Vec3 renderOrigin = renderOrigin(camera.pos);
        int bytes = SurfaceWriter.bytes(surfaceCount);
        boolean rebuild = this.storage == null || this.origin == null || !this.origin.equals(renderOrigin)
            || !this.sameGeometry(frame.surfaces);
        if (this.storage == null || this.storage.size() < bytes) {
            if (this.storage != null) {
                this.storage.close();
            }
            int capacity = Math.max(65536, Integer.highestOneBit(bytes - 1) * 2);
            this.staging = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder());
            this.storage = RenderSystem.getDevice().createBuffer(() -> "Power range surfaces",
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, capacity);
            rebuild = true;
        }
        // 形状和原点相对空间树可以跨镜头移动复用；每帧只更新相机矩阵、相机偏移和条纹相位。
        var buffer = this.staging.clear().limit(bytes);
        camera.viewRotationMatrix.get(0, buffer);
        Vec3 pos = camera.pos;
        buffer.putFloat(12, this.count);
        buffer.putFloat(48, (float) (pos.x - renderOrigin.x));
        buffer.putFloat(52, (float) (pos.y - renderOrigin.y));
        buffer.putFloat(56, (float) (pos.z - renderOrigin.z));
        double u = (pos.x + pos.y + pos.z) * 0.65 - frame.phase;
        buffer.putFloat(60, (float) (u - Math.floor(u)));
        int uploadBytes = HEADER_BYTES;
        if (rebuild) {
            // 树和代理边界使用原点相对坐标写入，避免镜头每次移动都重写整张 1--2 MiB 的表。
            SurfaceWriter writer = new SurfaceWriter(buffer, renderOrigin, this.count);
            int slot = 0;
            for (var batch : frame.surfaces) {
                int size = batch.ranges().size();
                if (size < 128) {
                    writer.write(batch);
                } else {
                    writer.write(batch, this.candidates(slot++, size));
                }
            }
            while (this.candidates.size() > slot) {
                this.candidates.removeLast();
            }
            this.geometry = List.copyOf(frame.surfaces);
            this.geometryBytes = writer.writtenBytes();
            this.origin = renderOrigin;
            uploadBytes = this.geometryBytes;
        }
        buffer.limit(uploadBytes);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.storage.slice(0, uploadBytes), buffer);
        this.uploaded = true;
    }

    private static Vec3 renderOrigin(Vec3 position) {
        return new Vec3(
            Math.floor(position.x / ORIGIN_SIZE) * ORIGIN_SIZE,
            Math.floor(position.y / ORIGIN_SIZE) * ORIGIN_SIZE,
            Math.floor(position.z / ORIGIN_SIZE) * ORIGIN_SIZE
        );
    }

    private boolean sameGeometry(List<SurfaceBatch> surfaces) {
        if (this.geometry.size() != surfaces.size()) {
            return false;
        }
        for (int i = 0; i < surfaces.size(); i++) {
            SurfaceBatch previous = this.geometry.get(i);
            SurfaceBatch current = surfaces.get(i);
            if (previous.rgb() != current.rgb() || previous.deficit() != current.deficit()
                || previous.transmission() != current.transmission() || previous.supplyCount() != current.supplyCount()
                || !previous.ranges().equals(current.ranges())) {
                return false;
            }
        }
        return true;
    }

    // 按本帧大网的顺序借用工作区。相邻帧的批次可换序，命中条件只依赖代理的边界和树形。
    private SurfaceCandidates candidates(int slot, int size) {
        if (slot == this.candidates.size()) {
            this.candidates.add(new SurfaceCandidates(size));
        }
        int capacity = this.candidates.get(slot).capacity();
        if (capacity < size || capacity > 4 * size) {
            this.candidates.set(slot, new SurfaceCandidates(size + size / 4));
        }
        return this.candidates.get(slot);
    }

    /// 在普通透明通道或每个 OIT 子通道内绘制，不修改深度缓冲区。
    ///
    /// @param pass 引擎拥有的当前渲染通道
    /// @param stage 改进透明度阶段，普通透明度传 `null`
    /// @return 本次通道实际绘制的范围数量
    public int draw(RenderPass pass, @Nullable OitStage stage) {
        // 在首次进入对应世界通道时解析管线，避免驱动延迟到摆放第一个设备才编译。
        var compiled = RenderSystem.getCompiledPipeline(pipeline(stage), pass.activeSubpass());
        if (this.count == 0 || this.storage == null || !this.uploaded) {
            return 0;
        }
        pass.setPipeline(compiled);
        pass.setUniform("Ranges", this.storage);
        pass.draw(6, this.count * 2, 0, 0);
        return this.count;
    }

    /// 在所有透明度阶段结束后清除提交状态。
    public void finish() {
        this.uploaded = false;
        this.count = 0;
    }

    /// 在世界卸载或客户端关闭时释放显存，可重复调用。
    @Override
    public void close() {
        this.finish();
        this.candidates.clear();
        this.geometry = List.of();
        this.geometryBytes = 0;
        this.origin = null;
        if (this.storage != null) {
            this.storage.close();
            this.storage = null;
            this.staging = ByteBuffer.allocate(0);
        }
    }
}
