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
        System.out.println("""
                1. Только переводы между счетами
                2. Все виды банковских операций
                """);
        BankSimulation.Mode mode = switch (readLine(input, "Выберите режим симуляции: ")) {
            case "1" -> BankSimulation.Mode.TRANSFERS_ONLY;
            case "2" -> BankSimulation.Mode.MIXED;
            default -> throw new IllegalArgumentException("Выберите режим 1 или 2");
        };
        boolean mixed = mode == BankSimulation.Mode.MIXED;
        int accounts = readInt(input, "Количество счетов");
        long balance = readAmount(input, "Начальный баланс каждого счёта");
        int threads = readInt(input, "Количество потоков");
        int attempts = readInt(input, mixed ? "Общее количество попыток операций" : "Общее количество попыток перевода");
        long maxAmount = readAmount(input, mixed ? "Максимальная сумма операции" : "Максимальная сумма перевода");
        BankSimulation.Result result = new BankSimulation(logger).run(accounts, balance, threads, attempts, maxAmount, mode);
        System.out.printf("""
                Отчёт о симуляции
                Счетов: %d
                Потоков: %d
                %s: %d
                Успешных операций: %d
                Отклонённых операций: %d
                Начальная общая сумма: %d коп.
                Счетов с отрицательным балансом: %d
                Время выполнения: %d мс
                """, result.accountCount(), result.threadCount(), mixed ? "Попыток операций" : "Попыток перевода",
                result.attempts(), result.successful(), result.rejected(), result.initialTotal(),
                result.negativeBalances(), result.elapsed().toMillis());

        if (mixed) {
            BankSimulation.OperationStats deposits = result.stats(BankSimulation.Operation.DEPOSIT);
            BankSimulation.OperationStats withdrawals = result.stats(BankSimulation.Operation.WITHDRAWAL);
            showOperationStats("Пополнения", deposits);
            showOperationStats("Снятия", withdrawals);
            showOperationStats("Переводы", result.stats(BankSimulation.Operation.TRANSFER));
            System.out.printf("""
                    Сумма успешных пополнений: %d коп.
                    Сумма успешных снятий: %d коп.
                    Ожидаемая конечная сумма: %d коп.
                    Фактическая конечная сумма: %d коп.
                    Проверка корректности балансов: %s
                    """, deposits.externalAmount(), withdrawals.externalAmount(),
                    result.expectedTotal(), result.actualTotal(), result.balancesCorrect() ? "пройдена" : "не пройдена");
        } else {
            System.out.printf("Конечная общая сумма: %d коп.%nОбщая сумма сохранилась: %s%n",
                    result.actualTotal(), result.totalPreserved() ? "да" : "нет");
        }
    }

    private static void showOperationStats(String label, BankSimulation.OperationStats stats) {
        System.out.printf("%s: попыток %d, успешных %d, отклонённых %d%n",
                label, stats.attempts(), stats.successful(), stats.rejected());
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
