import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

public final class Main {
    private static final String MENU = """
            1. Создать счёт
            2. Посмотреть все счета
            3. Пополнить счёт
            4. Снять средства
            5. Перевести средства
            6. Запустить многопоточную симуляцию
            7. Просмотреть журнал транзакций
            0. Выход
            """;

    public static void main(String[] args) {
        try (Scanner input = new Scanner(System.in, StandardCharsets.UTF_8)) {
            TransactionLogger bankLog = new TransactionLogger(Path.of("logs", "transactions.log"));
            TransactionLogger simulationLog = new TransactionLogger(Path.of("logs", "simulation.log"));
            runMenu(input, new Bank(bankLog), bankLog, simulationLog);
        } catch (IOException exception) {
            System.err.println("Не удалось открыть журнал: " + exception.getMessage());
        }
    }

    private static void runMenu(Scanner input, Bank bank, TransactionLogger bankLog,
                                TransactionLogger simulationLog) {
        System.out.println("Многопоточная банковская система");
        while (true) {
            System.out.println(MENU);
            try {
                switch (readLine(input, "Выберите пункт: ")) {
                    case "0" -> {
                        return;
                    }
                    case "1" -> {
                        Account account = bank.createAccount(readAmount(input, "Начальный баланс"));
                        System.out.println("Создан счёт №" + account.getId());
                    }
                    case "2" -> showAccounts(bank.getAccounts());
                    case "3" -> {
                        bank.deposit(readInt(input, "Номер счёта"), readAmount(input, "Сумма пополнения"));
                        System.out.println("Счёт пополнен.");
                    }
                    case "4" -> {
                        bank.withdraw(readInt(input, "Номер счёта"), readAmount(input, "Сумма снятия"));
                        System.out.println("Средства сняты.");
                    }
                    case "5" -> {
                        int sourceId = readInt(input, "Номер счёта отправителя");
                        int targetId = readInt(input, "Номер счёта получателя");
                        bank.transfer(sourceId, targetId, readAmount(input, "Сумма перевода"));
                        System.out.println("Перевод выполнен.");
                    }
                    case "6" -> runSimulation(input, simulationLog);
                    case "7" -> {
                        showJournal("Операции со счетами", bankLog);
                        showJournal("Операции симуляции", simulationLog);
                    }
                    default -> System.out.println("Неизвестный пункт меню.");
                }
            } catch (NoSuchElementException endOfInput) {
                return;
            } catch (IllegalArgumentException | IllegalStateException exception) {
                System.out.println("Ошибка: " + exception.getMessage());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                System.out.println("Симуляция прервана.");
                return;
            } catch (IOException exception) {
                System.out.println("Не удалось прочитать журнал: " + exception.getMessage());
            }
        }
    }

    private static void showAccounts(List<Account> accounts) {
        if (accounts.isEmpty()) {
            System.out.println("Счетов пока нет.");
        }
        for (Account account : accounts) {
            System.out.printf("Счёт №%d: %d коп.%n", account.getId(), account.getBalance());
        }
    }

    private static void runSimulation(Scanner input, TransactionLogger logger) throws InterruptedException {
        int accounts = readInt(input, "Количество счетов");
        long balance = readAmount(input, "Начальный баланс каждого счёта");
        int threads = readInt(input, "Количество потоков");
        int attempts = readInt(input, "Общее количество попыток перевода");
        long maxAmount = readAmount(input, "Максимальная сумма перевода");
        BankSimulation.Result result = new BankSimulation(logger).run(accounts, balance, threads, attempts, maxAmount);
        System.out.printf("""
                Отчёт о симуляции
                Счетов: %d
                Потоков: %d
                Попыток перевода: %d
                Успешных операций: %d
                Отклонённых операций: %d
                Начальная общая сумма: %d коп.
                Конечная общая сумма: %d коп.
                Счетов с отрицательным балансом: %d
                Общая сумма сохранилась: %s
                Время выполнения: %d мс
                """, result.accountCount(), result.threadCount(), result.attempts(), result.successful(),
                result.rejected(), result.initialTotal(), result.finalTotal(), result.negativeBalances(),
                result.totalPreserved() ? "да" : "нет", result.elapsed().toMillis());
    }

    private static void showJournal(String title, TransactionLogger logger) throws IOException {
        String contents = logger.read();
        System.out.println(title);
        System.out.print(contents.isEmpty() ? "Записей пока нет." + System.lineSeparator() : contents);
    }

    private static int readInt(Scanner input, String label) {
        try {
            return Integer.parseInt(readLine(input, label + ": "));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Введите целое число в диапазоне int");
        }
    }

    private static long readAmount(Scanner input, String label) {
        try {
            return Long.parseLong(readLine(input, label + " (в копейках): "));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Введите целую сумму в копейках в диапазоне long");
        }
    }

    private static String readLine(Scanner input, String prompt) {
        System.out.print(prompt);
        return input.nextLine().strip();
    }
}
