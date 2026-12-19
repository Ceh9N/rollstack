package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The engine is plain Java, so it can be reused and tested without the web application. */
class EngineIsolationTest {

    @Test
    void engineImportsNothingFromSpringOrTheApplication() throws IOException {
        Path engine = Path.of("src/main/java/dev/rollstack/packing");
        try (Stream<Path> files = Files.walk(engine)) {
            List<String> offending = files.filter(f -> f.toString().endsWith(".java"))
                    .flatMap(EngineIsolationTest::imports)
                    .filter(line -> line.contains("org.springframework") || line.contains("jakarta.")
                            || line.matches("import (static )?dev\\.rollstack\\.(?!packing\\.).*"))
                    .toList();
            assertThat(offending).isEmpty();
        }
    }

    private static Stream<String> imports(Path file) {
        try {
            return Files.readAllLines(file).stream().filter(line -> line.startsWith("import "));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
