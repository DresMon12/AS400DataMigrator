package model;

public class ServerAlias {
    private final String alias;
    private final String host;
    private final String defaultUser;

    public ServerAlias(String alias, String host, String defaultUser) {
        this.alias = alias == null ? "" : alias.trim();
        this.host = host == null ? "" : host.trim();
        this.defaultUser = defaultUser == null ? "" : defaultUser.trim();
    }

    public String getAlias() {
        return alias;
    }

    public String getHost() {
        return host;
    }

    public String getDefaultUser() {
        return defaultUser;
    }

    public String toLabel() {
        return alias + " (" + host + ")";
    }

    @Override
    public String toString() {
        return toLabel();
    }
}
