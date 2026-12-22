package shrinejar.roomscanner_accountservice.auth.dto;

/** A new access token and the refresh token that goes with it. Never sent as a body: the refresh token belongs in the cookie. */
public record TokenPair(
    String accessToken,
    String refreshToken) {}
