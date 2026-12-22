package shrinejar.roomscanner_catalogueservice.shared.web;

/**
 * Header that carries the signed-in provider's id.
 * Temporary: once login and the API Gateway exist, the id comes from the verified JWE instead.
 */
public final class ProviderIdHeader {

    public static final String NAME = "X-Provider-Id";

    private ProviderIdHeader() {}
}
