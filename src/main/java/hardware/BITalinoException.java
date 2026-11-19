package hardware;

public class BITalinoException extends Exception {
    private static final long serialVersionUID = 1L;
    public int code;

    public BITalinoException(BITalinoErrorTypes errorType) {
        super(errorType.getName());
        this.code = errorType.getValue();
    }
}