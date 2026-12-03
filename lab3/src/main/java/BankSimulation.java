import java.math.BigInteger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class BankSimulation {
    public enum Mode { TRANSFERS_ONLY, MIXED }

    public enum Operation { DEPOSIT, WITHDRAWAL, TRANSFER }

    private final TransactionLogger logger;

    public BankSimulation(TransactionLogger logger) {
        this.logger = logger;
    }

    public Result run(int accountCount, long initialBalance, int threadCount, int attempts, long maxAmount)
            throws InterruptedException {
        return run(accountCount, initialBalance, threadCount, attempts, maxAmount, Mode.TRANSFERS_ONLY);
    }

    public Result run(int accountCount, long initialBalance, int threadCount, int attempts, long maxAmount, Mode mode)
            throws InterruptedException {
        Objects.requireNonNull(mode);
        if (accountCount < 2) {
            throw new IllegalArgumentException("Для симуляции нужны минимум два счёта");
        }
        if (initialBalance < 0 || threadCount <= 0 || attempts <= 0 || maxAmount <= 0) {
            throw new IllegalArgumentException("Баланс должен быть неотрицательным, остальные параметры — положительными");
        }
        if (initialBalance > Long.MAX_VALUE / accountCount) {
            throw new IllegalArgumentException("Начальная общая сумма превышает диапазон long");
        }

        long startTime = System.nanoTime();
        long initialTotal = initialBalance * accountCount;
        Bank bank = new Bank(logger);
        for (int i = 0; i < accountCount; i++) {
            bank.createAccount(initialBalance);
        }
        List<Account> accounts = bank.getAccounts();
        Map<Operation, OperationStats> statistics = new EnumMap<>(Operation.class);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<Map<Operation, OperationStats>>> tasks = new ArrayList<>();
            for (int worker = 0; worker < threadCount; worker++) {
                int workerAttempts = attempts / threadCount + (worker < attempts % threadCount ? 1 : 0);
                TransactionTask task = new TransactionTask(bank, accounts, workerAttempts, maxAmount, mode);
                tasks.add(pool.submit(task, task.statistics()));
            }
            for (Future<Map<Operation, OperationStats>> future : tasks) {
                future.get().forEach((operation, stats) -> statistics.merge(operation, stats, OperationStats::plus));
            }
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Ошибка в потоке симуляции", exception.getCause());
        } finally {
            pool.shutdownNow();
        }

        BigInteger actualTotal = BigInteger.ZERO;
        int negativeBalances = 0;
        for (Account account : accounts) {
            long balance = account.getBalance();
            actualTotal = actualTotal.add(BigInteger.valueOf(balance));
            if (balance < 0) {
                negativeBalances++;
            }
        }
        return new Result(accountCount, threadCount, attempts, initialTotal, actualTotal, negativeBalances,
                Duration.ofNanos(System.nanoTime() - startTime), statistics);
    }

    public record OperationStats(int successful, int rejected, BigInteger externalAmount) {
        public int attempts() {
            return successful + rejected;
        }

        OperationStats plus(OperationStats other) {
            return new OperationStats(successful + other.successful, rejected + other.rejected,
                    externalAmount.add(other.externalAmount));
        }
    }

    public record Result(int accountCount, int threadCount, int attempts, long initialTotal, BigInteger actualTotal,
                         int negativeBalances, Duration elapsed, Map<Operation, OperationStats> statistics) {
        private static final OperationStats ZERO = new OperationStats(0, 0, BigInteger.ZERO);

        public Result {
            statistics = Map.copyOf(statistics);
        }

        public OperationStats stats(Operation operation) {
            return statistics.getOrDefault(operation, ZERO);
        }

        public int successful() {
            return statistics.values().stream().mapToInt(OperationStats::successful).sum();
        }

        public int rejected() {
            return statistics.values().stream().mapToInt(OperationStats::rejected).sum();
        }

        public BigInteger expectedTotal() {
            return BigInteger.valueOf(initialTotal).add(stats(Operation.DEPOSIT).externalAmount())
                    .subtract(stats(Operation.WITHDRAWAL).externalAmount());
        }

        public boolean balancesCorrect() {
            return negativeBalances == 0 && expectedTotal().equals(actualTotal);
        }

        /** Итог в формате long для исходного режима переводов. */
        public long finalTotal() {
            return actualTotal.longValueExact();
        }

        public boolean totalPreserved() {
            return BigInteger.valueOf(initialTotal).equals(actualTotal);
        }
    }
}
