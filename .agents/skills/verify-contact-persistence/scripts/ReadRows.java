import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.Base64;
import java.util.StringJoiner;

class ReadRows {
    public static void main(String[] args) throws Exception {
        try (var connection = DriverManager.getConnection(args[0], "sa", "");
             var statement = connection.createStatement()) {
            for (int query = 1; query < args.length; query++) {
                try (var rows = statement.executeQuery(args[query])) {
                    int columnCount = rows.getMetaData().getColumnCount();
                    while (rows.next()) {
                        var line = new StringJoiner("\t").add(Integer.toString(query - 1)).add(rows.getString(1));
                        for (int column = 2; column <= columnCount; column++) {
                            String value = rows.getString(column);
                            line.add(value == null ? "-" : Base64.getEncoder()
                                    .encodeToString(value.getBytes(StandardCharsets.UTF_8)));
                        }
                        System.out.println(line);
                    }
                }
            }
        }
    }
}
