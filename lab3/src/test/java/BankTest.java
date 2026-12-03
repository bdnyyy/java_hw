import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class BankTest {
    private final Bank bank = new Bank();

    @Test
    void createsAccountsWithUniqueIdsAndInitialBalances() {
        Account first = bank.createAccount(500);
        Account second = bank.createAccount(0);

        assertNotEquals(first.getId(), second.getId());
        assertEquals(500, first.getBalance());
        assertEquals(0, second.getBalance());
        assertEquals(List.of(first, second), bank.getAccounts());
    }

    @Test
    void depositsMoney() {
        Account account = bank.createAccount(100);

        bank.deposit(account.getId(), 75);

        assertEquals(175, account.getBalance());
    }

    @Test
    void withdrawsMoneyIncludingTheEntireBalance() {
        Account account = bank.createAccount(100);

        bank.withdraw(account.getId(), 40);
        assertEquals(60, account.getBalance());

        bank.withdraw(account.getId(), 60);
        assertEquals(0, account.getBalance());
    }

    @Test
    void rejectsOperationsWithInsufficientFunds() {
        Account source = bank.createAccount(100);
        Account target = bank.createAccount(20);

        assertThrows(IllegalArgumentException.class, () -> bank.withdraw(source.getId(), 101));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(source.getId(), target.getId(), 101));
        assertEquals(100, source.getBalance());
        assertEquals(20, target.getBalance());
    }

    @Test
    void transfersMoneyBetweenAccounts() {
        Account source = bank.createAccount(100);
        Account target = bank.createAccount(20);

        bank.transfer(source.getId(), target.getId(), 65);

        assertEquals(35, source.getBalance());
        assertEquals(85, target.getBalance());
    }

    @Test
    void rejectsInvalidInputs() {
        Account first = bank.createAccount(10);
        Account second = bank.createAccount(10);
        int invalidId = -1;

        assertThrows(IllegalArgumentException.class, () -> bank.createAccount(-1));
        assertThrows(IllegalArgumentException.class, () -> bank.deposit(first.getId(), -1));
        assertThrows(IllegalArgumentException.class, () -> bank.withdraw(first.getId(), 0));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(first.getId(), second.getId(), -1));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(first.getId(), first.getId(), 1));
        assertThrows(IllegalArgumentException.class, () -> bank.deposit(invalidId, 1));
        assertThrows(IllegalArgumentException.class, () -> bank.withdraw(invalidId, 1));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(invalidId, first.getId(), 1));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(first.getId(), invalidId, 1));
        assertEquals(10, first.getBalance());
        assertEquals(10, second.getBalance());
        assertEquals(2, bank.getAccounts().size());
    }

    @Test
    void rejectsOverflowWithoutChangingBalances() {
        Account source = bank.createAccount(10);
        Account target = bank.createAccount(Long.MAX_VALUE);

        assertThrows(IllegalArgumentException.class, () -> bank.deposit(target.getId(), 1));
        assertThrows(IllegalArgumentException.class, () -> bank.transfer(source.getId(), target.getId(), 1));
        assertEquals(10, source.getBalance());
        assertEquals(Long.MAX_VALUE, target.getBalance());
    }

    @Test
    void completesOpposingTransfersWithinDeadline() throws Exception {
        int workers = 8;
        int transfersPerWorker = 2_000;
        long startingBalance = 10_000;
        Account first = bank.createAccount(startingBalance);
        Account second = bank.createAccount(startingBalance);
        CyclicBarrier start = new CyclicBarrier(workers);
        ExecutorService pool = Executors.newFixedThreadPool(workers, task -> {
            Thread thread = new Thread(task, "opposing-transfers");
            thread.setDaemon(true);
            return thread;
        });
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int worker = 0; worker < workers; worker++) {
                Account source = worker % 2 == 0 ? first : second;
                Account target = source == first ? second : first;
                tasks.add(() -> {
                    start.await();
                    for (int attempt = 0; attempt < transfersPerWorker; attempt++) {
                        bank.transfer(source.getId(), target.getId(), 1);
                    }
                    return null;
                });
            }

            for (Future<Void> task : pool.invokeAll(tasks, 10, TimeUnit.SECONDS)) {
                task.get();
            }

            assertEquals(startingBalance, first.getBalance());
            assertEquals(startingBalance, second.getBalance());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void simulatesThousandsOfTransfersWithExactAttemptCount() throws InterruptedException {
        var result = new BankSimulation(null).run(15, 100, 8, 10_003, 150);

        assertEquals(15, result.accountCount());
        assertEquals(8, result.threadCount());
        assertEquals(10_003, result.attempts());
        assertEquals(result.attempts(), result.successful() + result.rejected());
        assertEquals(1_500, result.initialTotal());
        assertEquals(1_500, result.finalTotal());
        assertTrue(result.totalPreserved());
        assertEquals(0, result.negativeBalances());
    }

    @Test
    @Timeout(value = 15, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void mixedSimulationMatchesJournalAndBalances(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("mixed.log");
        TransactionLogger logger = new TransactionLogger(file);
        int accountCount = 8;
        int attempts = 3_001;
        var result = new BankSimulation(logger).run(accountCount, 100, 8, attempts, 1_000,
                BankSimulation.Mode.MIXED);

        List<String> entries = Files.readAllLines(file);
        assertEquals(accountCount + attempts, entries.size());
        List<String> operations = entries.subList(accountCount, entries.size());
        assertJournalStats(operations, "Пополнение", result.stats(BankSimulation.Operation.DEPOSIT), true);
        assertJournalStats(operations, "Снятие", result.stats(BankSimulation.Operation.WITHDRAWAL), true);
        assertJournalStats(operations, "Перевод", result.stats(BankSimulation.Operation.TRANSFER), false);
        assertEquals(attempts, result.attempts());
        assertEquals(attempts, result.successful() + result.rejected());
        assertEquals(attempts, result.statistics().values().stream()
                .mapToInt(BankSimulation.OperationStats::attempts).sum());
        assertTrue(operations.stream().map(line -> line.split(" [|] ", 3)[1]).distinct().count() > 1);

        BigInteger expected = BigInteger.valueOf(800)
                .add(result.stats(BankSimulation.Operation.DEPOSIT).externalAmount())
                .subtract(result.stats(BankSimulation.Operation.WITHDRAWAL).externalAmount());
        assertEquals(800, result.initialTotal());
        assertEquals(expected, result.expectedTotal());
        assertEquals(expected, result.actualTotal());
        assertEquals(0, result.negativeBalances());
        assertTrue(result.balancesCorrect());
    }

    @Test
    void appliesConcurrentDepositsWithdrawalsAndOpposingTransfers() throws Exception {
        Account first = bank.createAccount(10_000);
        Account second = bank.createAccount(10_000);
        List<Runnable> operations = List.of(
                () -> bank.deposit(first.getId(), 3),
                () -> bank.withdraw(second.getId(), 2),
                () -> bank.transfer(first.getId(), second.getId(), 1),
                () -> bank.transfer(second.getId(), first.getId(), 1));
        CyclicBarrier start = new CyclicBarrier(operations.size());
        ExecutorService pool = Executors.newFixedThreadPool(operations.size(), task -> {
            Thread thread = new Thread(task, "mixed-operations");
            thread.setDaemon(true);
            return thread;
        });
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (Runnable operation : operations) {
                tasks.add(() -> {
                    start.await();
                    for (int attempt = 0; attempt < 2_000; attempt++) {
                        operation.run();
                    }
                    return null;
                });
            }
            for (Future<Void> task : pool.invokeAll(tasks, 10, TimeUnit.SECONDS)) {
                task.get();
            }

            assertEquals(16_000, first.getBalance());
            assertEquals(6_000, second.getBalance());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertJournalStats(List<String> journal, String label,
                                           BankSimulation.OperationStats stats, boolean external) {
        List<String> entries = journal.stream().filter(line -> line.contains("операция=" + label + " |")).toList();
        List<String> successful = entries.stream().filter(line -> line.contains("результат=выполнена")).toList();
        assertTrue(stats.attempts() > 0);
        assertEquals(entries.size(), stats.attempts());
        assertEquals(successful.size(), stats.successful());
        assertEquals(entries.stream().filter(line -> line.contains("результат=отклонена")).count(), stats.rejected());
        BigInteger amount = BigInteger.ZERO;
        if (external) {
            for (String line : successful) {
                int start = line.indexOf("сумма=") + "сумма=".length();
                amount = amount.add(new BigInteger(line.substring(start, line.indexOf(" коп.", start))));
            }
        }
        assertEquals(amount, stats.externalAmount());
    }

    @Test
    void countsRejectionsWhenThereAreMoreThreadsThanAttempts() throws InterruptedException {
        var result = new BankSimulation(null).run(2, 0, 5, 3, Long.MAX_VALUE);

        assertEquals(0, result.successful());
        assertEquals(3, result.rejected());
        assertTrue(result.totalPreserved());
    }

    @Test
    void rejectsInvalidSimulationParameters() {
        BankSimulation simulation = new BankSimulation(null);

        assertThrows(IllegalArgumentException.class, () -> simulation.run(1, 0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> simulation.run(2, -1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> simulation.run(2, 0, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> simulation.run(2, 0, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> simulation.run(2, 0, 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> simulation.run(2, Long.MAX_VALUE, 1, 1, 1));
    }

    @Test
    void persistsConcurrentOperationsAndRejections(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("logs/transactions.log");
        TransactionLogger logger = new TransactionLogger(file);
        var result = new BankSimulation(logger).run(3, 0, 4, 101, 100);

        List<String> entries = Files.readAllLines(file);
        assertEquals(104, entries.size());
        assertEquals(101, result.rejected());
        assertTrue(entries.subList(3, entries.size()).stream().allMatch(entry ->
                entry.contains("поток=pool-") && entry.contains("операция=Перевод")
                        && entry.contains("результат=отклонена | причина=Недостаточно средств")));
        assertEquals(entries, new TransactionLogger(file).read().lines().toList());
    }
}
