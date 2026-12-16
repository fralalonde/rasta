package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.LinkedHashMap;
import java.util.Map;
import rasta.lang.Env;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/** {@code match subject { pattern [if guard] => body, ... }} as an expression. */
public final class MatchNode extends ExprNode {

    @Child
    private ExprNode subject;

    @Children
    private MatchArm[] arms;

    public MatchNode(ExprNode subject, MatchArm[] arms) {
        this.subject = subject;
        this.arms = arms;
    }

    @Override
    public Object eval(Env env) {
        Object value = subject.eval(env);
        for (MatchArm arm : arms) {
            Map<String, Object> bindings = new LinkedHashMap<>();
            if (!arm.pattern.match(value, env, bindings)) {
                continue;
            }
            Env armEnv = env.child();
            for (Map.Entry<String, Object> entry : bindings.entrySet()) {
                armEnv.declare(entry.getKey(), entry.getValue(), false);
            }
            if (arm.guard != null && !RastaValues.truthy(arm.guard.eval(armEnv), "match guard")) {
                continue;
            }
            return arm.body.eval(armEnv);
        }
        throw new RastaPanic("match: no arm matched");
    }
}
