package com.hytrans.app;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ModelPackCommitterTest {
    private static final String SHA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    private static ModelPackPlan.Entry entry(File dir, String name, String content) throws Exception {
        ModelPackPlan.FileSpec spec = new ModelPackPlan.FileSpec("models/" + name, "translation", "models",
                content.getBytes(StandardCharsets.UTF_8).length, SHA, true, true, 0);
        ModelPackPlan.Plan plan = ModelPackPlan.build(Collections.singletonList(spec));
        ModelPackPlan.Entry e = plan.entry("models/" + name);
        e.dst = new File(dir, name);
        e.tmp = new File(dir, name + ".packpart");
        Files.write(e.tmp.toPath(), content.getBytes(StandardCharsets.UTF_8));
        e.verified = true;
        return e;
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void replacesExistingFileAndRemovesBackup() throws Exception {
        File dir = Files.createTempDirectory("pack-commit").toFile();
        File old = new File(dir, "a.bin");
        Files.write(old.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        ModelPackPlan.Entry e = entry(dir, "a.bin", "new");
        ModelPackCommitter.commit(Collections.singletonList(e));
        assertEquals("new", read(old));
        assertFalse(new File(dir, "a.bin.packbak").exists());
        assertFalse(e.tmp.exists());
        assertFalse(new File(dir, "b.bin").exists());
        dir.delete();
    }

    @Test
    public void createsNewFileWhenDestinationAbsent() throws Exception {
        File dir = Files.createTempDirectory("pack-commit").toFile();
        ModelPackPlan.Entry e = entry(dir, "fresh.bin", "content");
        ModelPackCommitter.commit(Collections.singletonList(e));
        assertEquals("content", read(new File(dir, "fresh.bin")));
        dir.delete();
    }

    @Test
    public void rollsBackAllFilesWhenPlacementFails() throws Exception {
        File dir = Files.createTempDirectory("pack-commit").toFile();
        Files.write(new File(dir, "good.bin").toPath(), "oldGood".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "bad.bin").toPath(), "oldBad".getBytes(StandardCharsets.UTF_8));
        ModelPackPlan.Entry good = entry(dir, "good.bin", "newGood");
        ModelPackPlan.Entry bad = entry(dir, "bad.bin", "newBad");
        List<ModelPackPlan.Entry> active = new ArrayList<>();
        active.add(good);
        active.add(bad);
        ModelPackCommitter.Renamer failing = (from, to) ->
                !(from.getName().endsWith(".packpart") && "bad.bin".equals(to.getName())) && from.renameTo(to);
        IOException ex = assertThrows(IOException.class, () -> ModelPackCommitter.commit(active, failing));
        assertTrue(ex.getMessage().contains("保存文件失败"));
        assertEquals("oldGood", read(new File(dir, "good.bin")));
        assertEquals("oldBad", read(new File(dir, "bad.bin")));
        assertFalse(new File(dir, "good.bin.packbak").exists());
        assertFalse(new File(dir, "bad.bin.packbak").exists());
        dir.delete();
    }

    @Test
    public void rejectsUnverifiedOrMissingTempFilesWithoutTouchingDestination() throws Exception {
        File dir = Files.createTempDirectory("pack-commit").toFile();
        File old = new File(dir, "a.bin");
        Files.write(old.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        ModelPackPlan.Entry unverified = entry(dir, "a.bin", "new");
        unverified.verified = false;
        assertTrue(assertThrows(IOException.class, () -> ModelPackCommitter.commit(
                Collections.singletonList(unverified))).getMessage().contains("缺少文件"));
        assertEquals("old", read(old));

        ModelPackPlan.Entry missing = entry(dir, "a.bin", "new");
        assertTrue(missing.tmp.delete());
        assertTrue(assertThrows(IOException.class, () -> ModelPackCommitter.commit(
                Collections.singletonList(missing))).getMessage().contains("保存文件失败"));
        assertEquals("old", read(old));
        dir.delete();
    }
}
