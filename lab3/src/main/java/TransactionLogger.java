import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class TransactionLogger {
    private final Path file;

    public TransactionLogger(Path file) throws IOException {
        this.file = file.toAbsolutePath();
        Files.createDirectories(this.file.getParent());
        Files.writeString(this.file, "", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    synchronized void log(Transaction transaction) {
        try {
            Files.writeString(file, transaction.toLogLine() + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            System.err.println("Не удалось записать операцию в журнал " + file + ": " + exception.getMessage());
        }
    }

    public synchronized String read() throws IOException {
        return Files.readString(file);
    }
}
