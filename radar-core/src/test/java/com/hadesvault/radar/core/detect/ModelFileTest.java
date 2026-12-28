/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

public class ModelFileTest {
    private final Map<String, byte[]> assets = new HashMap<>();
    private String index;

    public ModelFileTest() throws Exception {
        put("a.onnx", "layers");
        put("a.bin", "weights");
        put("labels.txt", "person\ncar");
        index = "format=1\nruntime=onnxruntime\nfit=letterbox\nlabels=labels.txt\nlabels.sha256=" + sha("person\ncar")
                + "\nfile.1=a.onnx\nsha256.1=" + sha("layers") + "\nfile.2=a.bin\nsha256.2=" + sha("weights") + "\n";
    }

    private void put(String name, String text) {
        assets.put("detector/" + name, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha(String text) throws Exception {
        return ModelFile.hex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private ModelFile inspect(String runtime) {
        if (index != null) put("model.properties", index);
        return ModelFile.inspect(path -> {
            byte[] b = assets.get(path);
            if (b == null) throw new FileNotFoundException(path);
            return new ByteArrayInputStream(b);
        }, runtime);
    }

    @Test
    public void acceptsACompleteModel() {
        ModelFile m = inspect("onnxruntime");
        assertSame(ModelFile.Status.READY, m.status);
        assertNotNull(m.labels);
        assertEquals("[detector/a.onnx, detector/a.bin]", m.files.toString());
        assertTrue(m.keepsShape);
        index = index.replace("letterbox", "stretch");
        assertFalse(inspect("onnxruntime").keepsShape);
    }

    @Test
    public void saysWhatIsMissing() {
        assertSame(ModelFile.Status.NO_RUNTIME, inspect(null).status);
        assertSame(ModelFile.Status.BAD_MODEL, inspect("other").status);
        assets.clear();
        index = null;
        assertSame(ModelFile.Status.NO_MODEL, inspect("onnxruntime").status);
    }

    @Test
    public void refusesChangedFiles() {
        put("a.bin", "weightz");
        assertSame(ModelFile.Status.BAD_MODEL, inspect("onnxruntime").status);
        put("a.bin", "weights");
        put("labels.txt", "person\ncat");
        assertSame(ModelFile.Status.BAD_MODEL, inspect("onnxruntime").status);
        put("labels.txt", "person\ncar");
        assets.remove("detector/a.onnx");
        assertSame(ModelFile.Status.BAD_MODEL, inspect("onnxruntime").status);
    }

    @Test
    public void refusesADamagedIndex() {
        String good = index;
        for (String bad : new String[]{"", "format=2", good.replace("a.bin", "../a.bin"),
                good.replace("fit=letterbox", "fit=other"), good.replaceAll("sha256.2=.*", ""),
                good.replaceAll("(?m)^(file|sha256).*$", ""), good + "x=\\uZZZZ", good + "#".repeat(70_000)}) {
            index = bad;
            assertSame(ModelFile.Status.BAD_MODEL, inspect("onnxruntime").status);
        }
    }
}
