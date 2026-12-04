package bd.sihan.geotag.net;

/** The server answered, but with an error (403 bad key, 404 not found, ...) or an unreadable reply. */
public class ApiException extends Exception {
    public final int code;

    public ApiException(int code, String message) {
        super(message);
        this.code = code;
    }
}
