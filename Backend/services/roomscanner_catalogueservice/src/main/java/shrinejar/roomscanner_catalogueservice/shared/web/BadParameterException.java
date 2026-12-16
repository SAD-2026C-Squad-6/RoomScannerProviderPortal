package shrinejar.roomscanner_catalogueservice.shared.web;

/** A query parameter that cannot be used, such as a page size out of range. */
public class BadParameterException extends RuntimeException {

    private final String parameter;

    public BadParameterException(String parameter, String issue) {
        super(issue);
        this.parameter = parameter;
    }

    public String parameter() {
        return parameter;
    }
}
