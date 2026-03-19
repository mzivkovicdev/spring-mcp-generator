package ${basePackage}.governance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnMissingBean(ToolAuditSink.class)
public class JsonLinesFileToolAuditSink implements ToolAuditSink {

    private static final Logger log = LoggerFactory.getLogger(JsonLinesFileToolAuditSink.class);

    private final ObjectMapper objectMapper;
    private final Path sinkFilePath;

    public JsonLinesFileToolAuditSink(
            ObjectMapper objectMapper,
            Environment environment
    ) {
        this.objectMapper = objectMapper;
        String sinkFilePath = environment.getProperty(
                "generated.mcp.governance.audit.sink.file-path",
                "target/generated-mcp-audit/audit-events.jsonl"
        );
        this.sinkFilePath = Path.of(sinkFilePath).toAbsolutePath().normalize();
        log.info("Persistent tool audit sink initialized at {}", this.sinkFilePath);
    }

    @Override
    public synchronized void write(ToolAuditEvent event) {
        if (event == null) {
            return;
        }

        try {
            Path parent = sinkFilePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String line = objectMapper.writeValueAsString(event) + System.lineSeparator();
            Files.writeString(
                    sinkFilePath,
                    line,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Failed writing persistent tool audit event to " + sinkFilePath,
                    ex
            );
        }
    }
}
