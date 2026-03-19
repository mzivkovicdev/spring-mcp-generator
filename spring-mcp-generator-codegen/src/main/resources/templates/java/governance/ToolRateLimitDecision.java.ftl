package ${basePackage}.governance;

public record ToolRateLimitDecision(boolean allowed, String diagnostic) {

    public ToolRateLimitDecision {
        diagnostic = diagnostic == null ? "" : diagnostic;
    }

    public static ToolRateLimitDecision allow(String diagnostic) {
        return new ToolRateLimitDecision(true, diagnostic);
    }

    public static ToolRateLimitDecision deny(String diagnostic) {
        return new ToolRateLimitDecision(false, diagnostic);
    }
}
