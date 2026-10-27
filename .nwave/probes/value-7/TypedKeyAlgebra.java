import java.util.*;
import java.util.function.*;

/** Probe A: the exact semantics MetadataGenerator.buildTypedMapConversion relies on. */
public class TypedKeyAlgebra {
    public static void main(String[] a) {
        System.out.println("== 1. Boolean.parseBoolean is TOTAL and silently coercing ==");
        for (String k : new String[]{"true","false","TRUE","yes","1","banana",""}) {
            System.out.printf("  parseBoolean(%-7s) = %s%n", "\""+k+"\"", Boolean.parseBoolean(k));
        }

        System.out.println("== 2. post-parse HashMap collision (the forEach put in createProxy) ==");
        Map<String,String> merged = new LinkedHashMap<>();
        merged.put("true", "TrueVariant");
        merged.put("yes",  "YesVariant");
        Map<Boolean,String> boolVariants = new HashMap<>();
        merged.forEach((k,v) -> boolVariants.put(Boolean.parseBoolean(k), v));
        System.out.println("  2 distinct string keys -> " + boolVariants.size() + " typed keys: " + boolVariants);
        Map<String,String> reversed = new LinkedHashMap<>();
        reversed.put("yes",  "YesVariant");
        reversed.put("true", "TrueVariant");
        Map<Boolean,String> boolVariants2 = new HashMap<>();
        reversed.forEach((k,v) -> boolVariants2.put(Boolean.parseBoolean(k), v));
        System.out.println("  same two keys, other iteration order:      " + boolVariants2);
        System.out.println("  ORDER-DEPENDENT WINNER = " + !boolVariants.equals(boolVariants2));

        Map<String,String> ints = new LinkedHashMap<>();
        ints.put("1","OneVariant"); ints.put("01","ZeroOneVariant"); ints.put("+1","PlusOneVariant");
        Map<Integer,String> intVariants = new HashMap<>();
        ints.forEach((k,v) -> intVariants.put(Integer.parseInt(k), v));
        System.out.println("  INT: 3 distinct string keys -> " + intVariants);

        System.out.println("== 3. parseInt/parseLong/parseDouble on an unparseable key ==");
        for (String k : new String[]{"PREMIUM","1_000",""}) {
            try { Integer.parseInt(k); System.out.println("  parseInt(\""+k+"\") ok"); }
            catch (RuntimeException e) { System.out.println("  parseInt(\""+k+"\") -> " + e.getClass().getName() + ": " + e.getMessage()); }
        }
        try { Double.parseDouble("PREMIUM"); } catch (RuntimeException e) {
            System.out.println("  parseDouble(\"PREMIUM\") -> " + e.getClass().getName()); }

        System.out.println("== 4. canonical round-trip of variantKeyLiteral (String.valueOf) ==");
        double[] ds = {0.0, -0.0, 1.0, 0.5, 1e-3, 1e21, 1.0/3.0, Double.MIN_VALUE, Double.MAX_VALUE, Double.NaN, Double.POSITIVE_INFINITY};
        boolean allRoundTrip = true;
        for (double d : ds) {
            String lit = String.valueOf(d);
            double back = Double.parseDouble(lit);
            boolean eq = Double.valueOf(back).equals(Double.valueOf(d));
            allRoundTrip &= eq;
            System.out.printf("  %-24s -> %-24s Double.equals=%s%n", d, lit, eq);
        }
        System.out.println("  ALL doubles round-trip exactly through String.valueOf: " + allRoundTrip);
        System.out.println("  Double.valueOf(0.0).equals(-0.0) = " + Double.valueOf(0.0).equals(Double.valueOf(-0.0)));
        System.out.println("  Double.valueOf(NaN).equals(NaN)  = " + Double.valueOf(Double.NaN).equals(Double.valueOf(Double.NaN)));

        System.out.println("== 5. the proposed canonical-form predicate: String.valueOf(parse(k)).equals(k) ==");
        String[][] cases = {
            {"INT","1"},{"INT","01"},{"INT","+1"},{"INT"," 1"},{"INT","PREMIUM"},{"INT","-3"},
            {"LONG","9"},{"LONG","9L"},
            {"BOOLEAN","true"},{"BOOLEAN","false"},{"BOOLEAN","TRUE"},{"BOOLEAN","yes"},{"BOOLEAN",""},
            {"DOUBLE","0.5"},{"DOUBLE","1e2"},{"DOUBLE",".5"},{"DOUBLE","0.50"},{"DOUBLE","NaN"},
        };
        for (String[] c : cases) {
            System.out.printf("  %-8s %-10s canonical=%s%n", c[0], "\""+c[1]+"\"", canonical(c[0], c[1]));
        }
    }

    static String canonical(String type, String k) {
        try {
            String round = switch (type) {
                case "INT" -> String.valueOf(Integer.parseInt(k));
                case "LONG" -> String.valueOf(Long.parseLong(k));
                case "DOUBLE" -> String.valueOf(Double.parseDouble(k));
                case "BOOLEAN" -> String.valueOf(Boolean.parseBoolean(k));
                default -> k;
            };
            return round.equals(k) ? "ACCEPT" : "REFUSE (canonical form is \"" + round + "\")";
        } catch (RuntimeException e) {
            return "REFUSE (" + e.getClass().getSimpleName() + ")";
        }
    }
}
