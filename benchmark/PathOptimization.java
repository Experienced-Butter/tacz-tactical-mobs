import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.regex.Pattern;

/** Run with java benchmark/PathOptimization.java [--baseline] [--plain] from the repository root. */
public class PathOptimization {
    public static void main(String[] args) throws Exception {
        boolean baseline = List.of(args).contains("--baseline");
        String src = "src/main/java/com/example/tacztactical/core/terrain/";
        Path out = Files.createDirectories(Path.of("build/path-bench", baseline ? "baseline" : "current"));
        for (String file : List.of("TerrainRouter.java", "TerrainMap.java", "TerrainRoute.java")) {
            String source;
            if (baseline) {
                var git = new ProcessBuilder("git", "show", "c23e4b2:" + src + file).redirectError(ProcessBuilder.Redirect.INHERIT).start();
                source = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                if (git.waitFor() != 0) throw new IllegalStateException("Cannot load baseline " + file);
            } else source = Files.readString(Path.of(src, file));
            if (file.equals("TerrainRouter.java") && !List.of(args).contains("--plain")) {
                // Count accepted queue removals, including the goal but excluding stale entries.
                var hook = Pattern.compile("if \\((?:cur\\.index|current) == goal\\)").matcher(source);
                if (hook.results().count() != 1) throw new IllegalStateException("Review node settlement hook");
                source = hook.replaceFirst("PathOptimizationBenchmark.visited++; $0");
            }
            Files.writeString(out.resolve(file), source);
        }
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", out.toString(),
                out.resolve("TerrainRouter.java").toString(), out.resolve("TerrainMap.java").toString(),
                out.resolve("TerrainRoute.java").toString(), "benchmark/PathOptimizationBenchmark.java");
        if (result != 0) throw new IllegalStateException("Benchmark compilation failed");
        var run = new ProcessBuilder("java", "-Xms256m", "-Xmx256m", "-cp", out.toString(),
                "com.example.tacztactical.core.terrain.PathOptimizationBenchmark").inheritIO().start();
        if (run.waitFor() != 0) throw new IllegalStateException("Benchmark failed");
    }
}
