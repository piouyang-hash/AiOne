import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;

/**
 * 测试辅助：执行一条只读 SQL，并把结果以 JSON 数组打印到 stdout。
 * 用法：java -cp mysql-connector-j.jar MysqlQuery.java <url> <user> <password> <sql>
 */
public class MysqlQuery {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("usage: MysqlQuery <jdbcUrl> <user> <password> <sql>");
            System.exit(2);
        }
        Class.forName("com.mysql.cj.jdbc.Driver");
        try (Connection conn = DriverManager.getConnection(args[0], args[1], args[2]);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(args[3])) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            StringBuilder out = new StringBuilder("[");
            boolean firstRow = true;
            while (rs.next()) {
                if (!firstRow) {
                    out.append(',');
                }
                firstRow = false;
                out.append('{');
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) {
                        out.append(',');
                    }
                    out.append(json(meta.getColumnLabel(i))).append(':');
                    Object value = rs.getObject(i);
                    out.append(value == null ? "null" : json(String.valueOf(value)));
                }
                out.append('}');
            }
            out.append(']');
            System.out.println(out);
        }
    }

    private static String json(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 16);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}