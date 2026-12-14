package shrinejar.roomscanner_catalogueservice.shared.dto;

public record CityView(
    String cityId,
    String name,
    String countryCode,
    String timeZone) {}
