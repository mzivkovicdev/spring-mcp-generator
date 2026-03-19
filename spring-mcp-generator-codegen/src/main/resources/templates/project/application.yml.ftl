spring:
  application:
    name: ${project.artifactId}

generated:
  mcp:
    server:
      name: ${server.name}
      version: ${server.version}
    governance:
      enforcement-mode: basic-hooks
      audit:
        sink:
          file-path: target/generated-mcp-audit/audit-events.jsonl
  upstream:
    base-url: http://localhost:8080
    connect-timeout-ms: 1000
    read-timeout-ms: 3000
