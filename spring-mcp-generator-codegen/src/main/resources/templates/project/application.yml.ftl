spring:
  application:
    name: ${project.artifactId}

generated:
  mcp:
    server:
      name: ${server.name}
      version: ${server.version}
    governance:
      enforcement-mode: metadata-only
  upstream:
    base-url: http://localhost:8080
    connect-timeout-ms: 1000
    read-timeout-ms: 3000
