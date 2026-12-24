package shrinejar.roomscanner_catalogueservice.ownsearch;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchForm;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchPage;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** P1: the signed-in provider searches its own rooms (PP-SEARCH-S02, U01). */
@RestController
@RequestMapping(ApiPaths.SEARCH)
class OwnSearchController {

    private final OwnSearchApi ownSearchApi;

    OwnSearchController(OwnSearchApi ownSearchApi) {
        this.ownSearchApi = ownSearchApi;
    }

    @GetMapping
    OwnSearchPage search(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestParam(required = false) String cityId,
        @RequestParam(required = false) String term,
        @RequestParam(required = false) String providerType,
        @RequestParam(required = false) RoomType roomType,
        @RequestParam(required = false) Set<Amenity> amenities,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
        @RequestParam(required = false) Integer guests,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) {

        return ownSearchApi.search(providerId, new OwnSearchForm(
            cityId, term, providerType, roomType, amenities, checkIn, checkOut, guests, cursor, limit));
    }
}
