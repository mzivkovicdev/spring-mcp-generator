package dev.markozivkovic.springmcpgenerator.scannerspringmvc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpringControllerScannerSourceClasspathTest {

    @TempDir
    Path tempDir;

    @Test
    void sourceScanCompilesSpringControllerSourcesAndMapsSupportedOperations() throws Exception {
        Path sourceRoot = tempDir.resolve("src/main/java");
        Path demoPackage = sourceRoot.resolve("demo");
        Files.createDirectories(demoPackage);

        Files.writeString(demoPackage.resolve("OrdersController.java"), """
                package demo;

                import org.springframework.http.ResponseEntity;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.PathVariable;
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                @RequestMapping(\"/orders\")
                public class OrdersController {

                    @GetMapping(\"/{orderId}\")
                    public ResponseEntity<OrderResponse> getOrder(@PathVariable(\"orderId\") String orderId) {
                        return ResponseEntity.ok(new OrderResponse());
                    }
                }

                class OrderResponse {
                    String id;
                }
                """);

        SpringControllerScanner.ControllerScanReport report = new SpringControllerScanner()
                .analyzeSourceDirectory(sourceRoot);

        assertEquals(1, report.operations().size());
        assertEquals(1, report.supportedTools().size());
        assertEquals("OrdersController.getOrder", report.supportedTools().get(0).operationId());
    }
}
