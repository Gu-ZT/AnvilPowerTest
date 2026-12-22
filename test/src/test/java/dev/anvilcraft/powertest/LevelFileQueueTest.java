package dev.anvilcraft.powertest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelFileQueueTest {
    @TempDir
    Path root;

    @Test
    void snapshotIsFrozenAndBackupIsPreviousVersion() throws IOException {
        var work = new ArrayDeque<Runnable>();
        var queue = new LevelFileQueue(work::addLast);
        var dir = new LevelStorageSource.LevelDirectory(this.root);
        var tag = new CompoundTag();
        tag.putInt("v", 1);
        assertTrue(queue.submit(dir, tag));
        tag.putInt("v", 2);
        assertFalse(Files.exists(dir.dataFile()));
        work.removeFirst().run();
        assertTrue(queue.submit(dir, tag));
        work.removeFirst().run();
        assertTrue(queue.await());
        assertEquals(1, NbtIo.readCompressed(dir.oldDataFile(), NbtAccounter.unlimitedHeap()).getIntOr("v", 0));
        assertEquals(2, NbtIo.readCompressed(dir.dataFile(), NbtAccounter.unlimitedHeap()).getIntOr("v", 0));
    }

    @Test
    void barrierCannotOvertakePendingIo() throws Exception {
        var work = new ArrayDeque<Runnable>();
        var queue = new LevelFileQueue(work::addLast);
        var dir = new LevelStorageSource.LevelDirectory(this.root);
        assertTrue(queue.submit(dir, new CompoundTag()));
        try (var executor = Executors.newSingleThreadExecutor()) {
            var waiting = executor.submit(queue::await);
            try {
                assertThrows(TimeoutException.class, () -> waiting.get(50, TimeUnit.MILLISECONDS));
            } finally {
                work.removeFirst().run();
            }
            assertTrue(waiting.get(5, TimeUnit.SECONDS));
        }
        assertTrue(Files.isRegularFile(dir.dataFile()));
    }

    @Test
    void rejectedOrFailedWriteDoesNotReportSuccessOrPoisonNextSave() {
        var dir = new LevelStorageSource.LevelDirectory(this.root);
        var rejected = new LevelFileQueue(task -> {
            throw new RejectedExecutionException();
        });
        assertFalse(rejected.submit(dir, new CompoundTag()));
        assertFalse(Files.exists(dir.dataFile()));
        var queue = new LevelFileQueue(Runnable::run);
        var missing = new LevelStorageSource.LevelDirectory(this.root.resolve("absent"));
        assertTrue(queue.submit(missing, new CompoundTag()));
        assertFalse(queue.await());
        assertTrue(queue.submit(dir, new CompoundTag()));
        assertTrue(queue.await());
    }
}
