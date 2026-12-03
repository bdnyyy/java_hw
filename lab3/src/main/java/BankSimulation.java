import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

public final class BankSimulation {
    private final TransactionLogger logger;

    public BankSimulation(TransactionLogger logger) {
        this.logger = logger;
    }

    public Result run(int accountCount, long initialBalance, int threadCount, int attempts, long maxAmount)
            throws InterruptedException {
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
        AtomicInteger successful = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<?>> tasks = new ArrayList<>();
            for (int worker = 0; worker < threadCount; worker++) {
                int workerAttempts = attempts / threadCount + (worker < attempts % threadCount ? 1 : 0);
                tasks.add(pool.submit(new TransactionTask(bank, accounts, workerAttempts, maxAmount, successful)));
            }
            for (Future<?> task : tasks) {
                task.get();
            }
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Ошибка в потоке симуляции", exception.getCause());
        } finally {
            pool.shutdownNow();
        }

        long finalTotal = 0;
        int negativeBalances = 0;
        for (Account account : accounts) {
            long balance = account.getBalance();
            finalTotal = Math.addExact(finalTotal, balance);
            if (balance < 0) {
                negativeBalances++;
            }
        }
        return new Result(accountCount, threadCount, attempts, successful.get(), attempts - successful.get(),
                initialTotal, finalTotal, negativeBalances, Duration.ofNanos(System.nanoTime() - startTime));
    }

    public record Result(int accountCount, int threadCount, int attempts, int successful, int rejected,
                         long initialTotal, long finalTotal, int negativeBalances, Duration elapsed) {
        public boolean totalPreserved() {
            return initialTotal == finalTotal;
        }
    }
}
