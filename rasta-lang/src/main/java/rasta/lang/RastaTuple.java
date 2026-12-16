package rasta.lang;

import java.util.List;

/** Immutable tuple value. Index with .0, .1, ... */
public record RastaTuple(List<Object> items) {

    public RastaTuple {
        items = List.copyOf(items);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(RastaValues.display(items.get(i)));
        }
        if (items.size() == 1) {
            sb.append(',');
        }
        return sb.append(')').toString();
    }
}
