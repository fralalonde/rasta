package rasta.lang;

/** Error value wrapper. Unions carry success or {@code Err<E>}. */
public record RastaErr(Object value) {

    @Override
    public String toString() {
        return "Err(" + RastaValues.display(value) + ")";
    }
}
