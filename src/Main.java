import config.AppConfig;
import ui.DesktopAppFrame;
import ui.UiTheme;

import javax.swing.SwingUtilities;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;

public class Main {
    public static void main(String[] args) {
        final Path baseDir = resolveBaseDir();
        final AppConfig.LoadResult loadResult = AppConfig.load(baseDir.resolve(AppConfig.DEFAULT_CONFIG_FILE));

        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                UiTheme.installLookAndFeel();
                DesktopAppFrame frame = new DesktopAppFrame(
                        baseDir,
                        loadResult.getConfig(),
                        loadResult.getSourceDescription()
                );
                frame.setVisible(true);
            }
        });
    }

    private static Path resolveBaseDir() {
        try {
            CodeSource codeSource = Main.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                URI uri = codeSource.getLocation().toURI();
                Path location = Paths.get(uri).toAbsolutePath().normalize();
                if (Files.isRegularFile(location)) {
                    Path parent = location.getParent();
                    if (parent != null) {
                        return parent;
                    }
                }
            }
        } catch (Exception ignored) {
            // Se usa el directorio de trabajo actual como respaldo
        }
        return Paths.get("").toAbsolutePath().normalize();
    }
}
