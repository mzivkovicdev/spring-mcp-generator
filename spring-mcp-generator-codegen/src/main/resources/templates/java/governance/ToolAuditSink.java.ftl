package ${basePackage}.governance;

@FunctionalInterface
public interface ToolAuditSink {

    void write(ToolAuditEvent event);
}
