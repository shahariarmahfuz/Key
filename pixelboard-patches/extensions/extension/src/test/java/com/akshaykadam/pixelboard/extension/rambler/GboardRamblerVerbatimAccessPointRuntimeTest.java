package com.akshaykadam.pixelboard.extension.rambler;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.junit.Assert;
import org.junit.Test;

public final class GboardRamblerVerbatimAccessPointRuntimeTest {

    private static ClassLoader compileFixtures(String... sources) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Assert.assertNotNull("JDK compiler required for fixture test", compiler);
        Path dir = Files.createTempDirectory("vixa-widget-modes-");
        dir.toFile().deleteOnExit();
        String[] paths = new String[sources.length / 2];
        for (int i = 0; i < sources.length; i += 2) {
            Path src = dir.resolve(sources[i]);
            Files.write(src, sources[i + 1].getBytes(StandardCharsets.UTF_8));
            src.toFile().deleteOnExit();
            paths[i / 2] = src.toString();
        }
        int rc = compiler.run(null, null, null, paths);
        Assert.assertEquals("Fixture compilation failed: " + Arrays.toString(paths), 0, rc);
        for (File f : dir.toFile().listFiles()) {
            f.deleteOnExit();
        }
        return new URLClassLoader(new URL[]{dir.toUri().toURL()}, null);
    }

    @Test
    public void resolveWidgetModesEnumSelectsEnumCandidateOverNonEnumClass() throws Exception {
        ClassLoader loader = compileFixtures(
                "msa.java", "public enum msa { STYLUS, RAMBLER, VOICE }",
                "pwu.java", "public final class pwu {}");
        Class<?> resolved = GboardRamblerVerbatimAccessPointRuntime.resolveWidgetModesEnum(loader);
        Assert.assertNotNull(resolved);
        Assert.assertEquals("msa", resolved.getName());
        Assert.assertTrue(resolved.isEnum());
    }

    @Test
    public void resolveWidgetModesEnumFallsBackToPwuWhenEnum() throws Exception {
        ClassLoader loader = compileFixtures(
                "pwu.java", "public enum pwu { STYLUS, RAMBLER }");
        Class<?> resolved = GboardRamblerVerbatimAccessPointRuntime.resolveWidgetModesEnum(loader);
        Assert.assertNotNull(resolved);
        Assert.assertEquals("pwu", resolved.getName());
        Assert.assertTrue(resolved.isEnum());
    }

    @Test
    public void resolveWidgetModesEnumSkipsNonEnumPwuAndReturnsNull() throws Exception {
        ClassLoader loader = compileFixtures(
                "msa.java", "public final class msa {}",
                "pwu.java", "public final class pwu {}");
        Assert.assertNull(GboardRamblerVerbatimAccessPointRuntime.resolveWidgetModesEnum(loader));
        Assert.assertNull(GboardRamblerVerbatimAccessPointRuntime.resolveWidgetModesEnum(null));
    }
}
