import java.util.*;
/** Probe A, addendum: the BOOLEAN collision shape the first run did not isolate. */
public class BooleanCollision {
    public static void main(String[] a) {
        // A legitimate "false" variant plus a non-canonical "yes" variant both parse to Boolean.FALSE.
        for (String[] order : new String[][]{{"false","yes"},{"yes","false"}}) {
            Map<String,String> merged = new LinkedHashMap<>();
            merged.put(order[0], order[0].equals("false") ? "FalseVariant" : "YesVariant");
            merged.put(order[1], order[1].equals("false") ? "FalseVariant" : "YesVariant");
            Map<Boolean,String> typed = new HashMap<>();
            merged.forEach((k,v) -> typed.put(Boolean.parseBoolean(k), v));
            System.out.println("  insertion " + Arrays.toString(order) + " -> " + typed);
        }
        // And what a HashMap (not LinkedHashMap) actually iterates, which is what the catalog hands over.
        Map<String,String> hash = new HashMap<>();
        hash.put("1","OneVariant"); hash.put("01","ZeroOneVariant"); hash.put("+1","PlusOneVariant");
        System.out.println("  HashMap iteration order of {1,01,+1} = " + hash.keySet());
        Map<Integer,String> typedInt = new HashMap<>();
        hash.forEach((k,v) -> typedInt.put(Integer.parseInt(k), v));
        System.out.println("  3 INT string keys -> " + typedInt + "  (size " + typedInt.size() + ")");
    }
}
