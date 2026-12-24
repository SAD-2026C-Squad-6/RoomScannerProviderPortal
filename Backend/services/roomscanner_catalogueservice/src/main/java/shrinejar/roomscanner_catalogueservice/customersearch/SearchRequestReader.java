package shrinejar.roomscanner_catalogueservice.customersearch;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.city.CityExternalApi;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPosition;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderSearch;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomSearch;
import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerException;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.search.SearchRules;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import tools.jackson.databind.JsonNode;

/** Checks CP's search fields against the rules agreed with CP. Every wrong field is named in one INVALID_REQUEST. */
@Component
class SearchRequestReader {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 50;

    private final CityExternalApi cityExternalApi;

    SearchRequestReader(CityExternalApi cityExternalApi) {
        this.cityExternalApi = cityExternalApi;
    }

    ProviderSearch providerSearch(JsonNode data) {
        Fields fields = new Fields(data);
        String cityId = city(fields);
        ProviderSearch search = new ProviderSearch(
            query(fields, cityId, null), stay(fields, cityId), position(fields), pageSize(fields));
        fields.refuseIfWrong();
        return search;
    }

    /** The same fields plus the provider. Its rooms come in one reply, so a cursor or page size is not looked at. */
    RoomSearch roomSearch(JsonNode data) {
        Fields fields = new Fields(data);
        UUID providerId = fields.id("providerId");
        String cityId = city(fields);
        RoomSearch search = new RoomSearch(query(fields, cityId, providerId), stay(fields, cityId));
        fields.refuseIfWrong();
        return search;
    }

    /** The city when it is one of ours, else null and a problem. */
    private String city(Fields fields) {
        String cityId = fields.text("cityId");
        if (cityId == null) {
            fields.require("cityId");
            return null;
        }
        if (cityExternalApi.findCity(cityId).isEmpty()) {
            fields.wrong("cityId", "Is not in the city list");
            return null;
        }
        return cityId;
    }

    private static SearchQuery query(Fields fields, String cityId, UUID providerId) {
        String keyword = fields.text("keyword");
        if (keyword != null && keyword.length() > SearchRules.KEYWORD_MAX) {
            fields.wrong("keyword", "Must have 1 to " + SearchRules.KEYWORD_MAX + " characters");
        }
        return new SearchQuery(cityId, providerId, keyword, fields.codes("providerTypes", ProviderType.class),
            fields.codes("roomTypes", RoomType.class), fields.codes("amenities", Amenity.class));
    }

    private Stay stay(Fields fields, String cityId) {
        LocalDate checkIn = fields.date("checkIn");
        LocalDate checkOut = fields.date("checkOut");
        if (checkIn == null || checkOut == null) {
            return null;   // each one is already named as missing or wrong
        }
        Map<String, String> problems = SearchRules.problemsWith(checkIn, checkOut, cityExternalApi.today(cityId));
        problems.forEach(fields::wrong);
        return problems.isEmpty() ? new Stay(checkIn, checkOut) : null;
    }

    private static ProviderPosition position(Fields fields) {
        String cursor = fields.text("cursor");
        if (cursor == null) {
            return null;
        }
        ProviderPosition position = ProviderPosition.fromCursor(cursor).orElse(null);
        if (position == null) {
            fields.wrong("cursor", "Send the nextCursor of the previous page, or leave it out");
        }
        return position;
    }

    private static int pageSize(Fields fields) {
        JsonNode pageSize = fields.value("pageSize");
        if (pageSize == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (!pageSize.isInt() || pageSize.intValue() < 1 || pageSize.intValue() > MAX_PAGE_SIZE) {
            fields.wrong("pageSize", "Must be a whole number from 1 to " + MAX_PAGE_SIZE);
            return DEFAULT_PAGE_SIZE;
        }
        return pageSize.intValue();
    }

    /** Reads single fields and remembers everything that is wrong with them. */
    private static final class Fields {

        private final JsonNode data;
        private final List<PartnerError.Detail> problems = new ArrayList<>();

        Fields(JsonNode data) {
            this.data = data;
        }

        void wrong(String field, String issue) {
            problems.add(new PartnerError.Detail(field, issue));
        }

        /** Names the field as missing, unless something else is already wrong with it. */
        void require(String field) {
            if (problems.stream().noneMatch(problem -> problem.field().equals(field))) {
                wrong(field, "Is required");
            }
        }

        void refuseIfWrong() {
            if (!problems.isEmpty()) {
                throw new PartnerException(new PartnerError(PartnerError.INVALID_REQUEST, "The search is not valid", problems));
            }
        }

        /** Null when the field is missing or null. */
        JsonNode value(String field) {
            JsonNode value = data.get(field);
            return value == null || value.isNull() ? null : value;
        }

        /** Null when the field is missing, blank or not text; not text is a problem. */
        String text(String field) {
            JsonNode value = value(field);
            if (value == null) {
                return null;
            }
            if (!value.isString()) {
                wrong(field, "Must be text");
                return null;
            }
            return value.stringValue().isBlank() ? null : value.stringValue();
        }

        LocalDate date(String field) {
            String text = text(field);
            if (text == null) {
                require(field);
                return null;
            }
            try {
                return LocalDate.parse(text);
            } catch (DateTimeParseException ex) {
                wrong(field, "Must be a date like 2027-01-15");
                return null;
            }
        }

        UUID id(String field) {
            String text = text(field);
            if (text == null) {
                require(field);
                return null;
            }
            try {
                return UUID.fromString(text);
            } catch (IllegalArgumentException ex) {
                wrong(field, "Must be a UUID");
                return null;
            }
        }

        <E extends Enum<E>> Set<E> codes(String field, Class<E> type) {
            Set<E> codes = EnumSet.noneOf(type);
            JsonNode values = value(field);
            if (values == null) {
                return codes;
            }
            boolean known = values.isArray();
            for (JsonNode value : values) {
                Optional<E> code = Arrays.stream(type.getEnumConstants())
                    .filter(each -> value.isString() && each.name().equals(value.stringValue())).findAny();
                code.ifPresent(codes::add);
                known &= code.isPresent();
            }
            if (!known) {
                wrong(field, "Must be a list of " + String.join(", ", Arrays.stream(type.getEnumConstants()).map(Enum::name).toList()));
            }
            return codes;
        }
    }
}
