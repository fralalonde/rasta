package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.NodeField;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.frame.VirtualFrame;
import java.util.Objects;

/** DSL-specialized literal equality used by pattern matching. */
@NodeChild("subject")
@NodeField(name = "literal", type = Object.class)
public abstract class LiteralTestNode extends RastaNode {

    protected abstract Object getLiteral();

    @Specialization
    protected boolean matches(long subject) {
        return getLiteral() instanceof Long literal && literal == subject;
    }

    @Specialization
    protected boolean matches(double subject) {
        return getLiteral() instanceof Double literal && literal == subject;
    }

    @Specialization
    protected boolean matches(boolean subject) {
        return getLiteral() instanceof Boolean literal && literal == subject;
    }

    @Specialization
    protected boolean matches(String subject) {
        return getLiteral() instanceof String literal && literal.equals(subject);
    }

    @Specialization
    protected boolean matches(Object subject) {
        return Objects.equals(getLiteral(), subject);
    }

    @Override
    public abstract boolean executeBoolean(VirtualFrame frame);
}
