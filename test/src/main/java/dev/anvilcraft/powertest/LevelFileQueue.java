package dev.anvilcraft.powertest;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/// 集成测试世界的可选非强制保存。每个世界至多一份未完成的快照，IO 线程不接触 NBT、注册表或游戏对象。
public final class LevelFileQueue {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<LevelStorageSource.LevelStorageAccess> CAPTURE = new ThreadLocal<>();
    private final Executor executor;
    private @Nullable CompletableFuture<Void> pending;

    /// 创建指定执行器的异步存档写入队列。
    ///
    /// @param executor 执行文件写入任务的后台执行器
    public LevelFileQueue(Executor executor) {
        this.executor = executor;
    }

    /// 不改变游戏构造世界 NBT 和 NeoForge 附加数据的过程，仅标识本次调用允许后台写入。
    ///
    /// @param access 目标世界存储句柄
    /// @param save 触发世界保存的回调
    public static void capture(LevelStorageSource.LevelStorageAccess access, Runnable save) {
        var previous = CAPTURE.get();
        try {
            CAPTURE.set(access);
            save.run();
        } finally {
            if (previous == null) {
                CAPTURE.remove();
            } else {
                CAPTURE.set(previous);
            }
        }
    }

    /// 判断当前线程是否正在捕获指定世界的后台写入请求。
    ///
    /// @param access 目标世界存储句柄
    /// @return 正在捕获时返回 `true`
    public static boolean capturing(LevelStorageSource.LevelStorageAccess access) {
        return CAPTURE.get() == access;
    }

    /// 在主线程压缩世界数据并提交后台写入，提交前等待上一份快照完成。
    ///
    /// @param directory 世界存储目录
    /// @param data 待保存的世界根标签
    /// @return 成功进入后台队列返回 `true`；前序任务失败或提交被拒绝时返回 `false`
    public synchronized boolean submit(LevelStorageSource.LevelDirectory directory, CompoundTag data) {
        if (!this.await()) {
            return false;
        }
        try {
            var buffer = new ByteArrayOutputStream();
            NbtIo.writeCompressed(data, buffer);
            byte[] bytes = buffer.toByteArray();
            long start = System.nanoTime();
            this.pending = CompletableFuture.runAsync(() -> write(directory, bytes, start), this.executor)
                .whenComplete((ignored, failure) -> {
                    if (failure != null) {
                        LOGGER.error("Failed to write world metadata for {}", directory.path(), failure);
                    }
                });
            return true;
        } catch (IOException | RejectedExecutionException failure) {
            LOGGER.warn("Cannot queue level.dat; using synchronous save", failure);
            return false;
        }
    }

    private static void write(LevelStorageSource.LevelDirectory directory, byte[] bytes, long start) {
        try {
            Path temporary = Files.createTempFile(directory.path(), "level", ".dat");
            // 压缩在主线程完成，临时文件与 NbtIo 的路径写入保持一致，要求同步写入磁盘后再替换目标文件。
            Files.write(temporary, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.SYNC);
            if (!Util.safeReplaceOrMoveFile(directory.dataFile(), temporary, directory.oldDataFile(), false)) {
                throw new IOException("Cannot install " + temporary);
            }
            long elapsed = System.nanoTime() - start;
            if (Boolean.getBoolean("anvilpowertest.verifySnapshot")) {
                if (!Arrays.equals(bytes, Files.readAllBytes(directory.dataFile()))) {
                    throw new IOException("level.dat does not match captured snapshot");
                }
                System.out.println("PERF SNAPSHOT verified=true bytes=" + bytes.length + " write=" + elapsed / 1e6);
            }
        } catch (IOException failure) {
            throw new CompletionException(failure);
        }
    }

    /// 等待前一份快照写入完成，供后续读写、备份、恢复或释放世界锁前同步状态。
    ///
    /// @return 无待处理任务或前一份写入成功时返回 `true`；前一份写入失败时返回 `false`
    public synchronized boolean await() {
        if (this.pending != null) {
            try {
                this.pending.join();
            } catch (CompletionException failure) {
                // 已在完成回调记录。下一次保存回退原版，不得阻止随后关服、同步存盘或释放世界锁。
                return false;
            } finally {
                this.pending = null;
            }
        }
        return true;
    }
}
