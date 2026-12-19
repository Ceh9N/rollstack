package dev.rollstack.round;

/** A request a round cannot accept. {@code code} is stable, so clients can rely on it. */
public final class RoundException extends RuntimeException {

    public enum Kind {
        NOT_FOUND,
        CONFLICT,
        UNPROCESSABLE
    }

    private final Kind kind;
    private final String code;

    private RoundException(Kind kind, String code, String detail) {
        super(detail);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }

    static RoundException notFound(String code, String detail) {
        return new RoundException(Kind.NOT_FOUND, code, detail);
    }

    static RoundException conflict(String code, String detail) {
        return new RoundException(Kind.CONFLICT, code, detail);
    }

    static RoundException unprocessable(String code, String detail) {
        return new RoundException(Kind.UNPROCESSABLE, code, detail);
    }
}
