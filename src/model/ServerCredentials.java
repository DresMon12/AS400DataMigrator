package model;

import java.util.Arrays;

public class ServerCredentials {
    private final String alias;
    private final String host;
    private final String user;
    private final char[] password;

    public ServerCredentials(String alias, String host, String user, char[] password) {
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("El host o IP del servidor es obligatorio.");
        }
        if (user == null || user.trim().isEmpty()) {
            throw new IllegalArgumentException("El usuario no puede estar vacio.");
        }
        this.alias = alias == null ? "" : alias.trim();
        this.host = host.trim();
        this.user = user.trim();
        this.password = password == null ? new char[0] : Arrays.copyOf(password, password.length);
    }

    public String getAlias() {
        return alias;
    }

    public String getHost() {
        return host;
    }

    public String getUser() {
        return user;
    }

    public String getPasswordAsString() {
        return new String(password);
    }

    public void clearPassword() {
        Arrays.fill(password, '\0');
    }

    public String getDisplayName() {
        if (!alias.isEmpty()) {
            return alias + " (" + host + ")";
        }
        return host;
    }

    @Override
    public String toString() {
        return "ServerCredentials{host='" + host + "', user='" + user + "', password='***'}";
    }
}
