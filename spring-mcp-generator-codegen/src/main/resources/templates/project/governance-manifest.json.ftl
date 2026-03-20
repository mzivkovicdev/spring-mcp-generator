{
  "schemaVersion": "${governanceManifestSchemaVersion?j_string}",
  "sourceType": "${governanceSourceType?j_string}",
  "server": {
    "name": "${server.name?j_string}",
    "version": "${server.version?j_string}"
  },
  "project": {
    "groupId": "${project.groupId?j_string}",
    "artifactId": "${project.artifactId?j_string}",
    "version": "${project.version?j_string}",
    "basePackage": "${project.basePackage?j_string}"
  },
  "toolCount": ${governanceManifestTools?size?c},
  "tools": [
<#list governanceManifestTools as tool>
    {
      "operationId": "${tool.operationId?j_string}",
      "toolName": "${tool.toolName?j_string}",
      "exposedName": "${tool.exposedName?j_string}",
      "origin": {
        "type": "${tool.sourceType?j_string}",
        "sourceReference": "${tool.sourceReference?j_string}"
      },
      "transport": {
        "httpMethod": "${tool.httpMethod?j_string}",
        "path": "${tool.path?j_string}"
      },
      "input": {
        "fieldCount": ${tool.inputFieldNames?size?c},
        "fieldNames": [<#list tool.inputFieldNames as fieldName>"${fieldName?j_string}"<#if fieldName_has_next>, </#if></#list>],
        "sources": [<#list tool.inputSources as source>"${source?j_string}"<#if source_has_next>, </#if></#list>]
      },
      "governance": {
        "enabled": ${tool.enabled?c},
        "exposure": {
          "exposed": ${tool.exposed?c},
          "level": "${tool.exposureLevel?j_string}"
        },
        "authRequired": ${tool.authRequired?c},
        "audit": {
          "enabled": ${tool.auditEnabled?c},
          "maskFields": [<#list tool.auditMaskFields as field>"${field?j_string}"<#if field_has_next>, </#if></#list>]
        },
        "rateLimit": {
          "requestsPerMinute": <#if tool.requestsPerMinute??>${tool.requestsPerMinute?c}<#else>null</#if>
        },
        "tags": [<#list tool.tags as tag>"${tag?j_string}"<#if tag_has_next>, </#if></#list>]
      }
    }<#if tool_has_next>,</#if>
</#list>
  ]
}
