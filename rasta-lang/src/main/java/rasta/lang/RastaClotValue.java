package rasta.lang;

/** A Clot caught as a value. Carries the reason. No stack-trace worship. */
public record RastaClotValue(String message) {

    @Override
    public String toString() {
        return "Clot(" + message + ")";
    }
}
