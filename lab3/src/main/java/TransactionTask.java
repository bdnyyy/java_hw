import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

final class TransactionTask implements Runnable {
    private final Bank bank;
    private final List<Account> accounts;
    private final int attempts;
    private final long maxAmount;
    private final AtomicInteger successful;

    TransactionTask(Bank bank, List<Account> accounts, int attempts, long maxAmount, AtomicInteger successful) {
        this.bank = bank;
        this.accounts = accounts;
        this.attempts = attempts;
        this.maxAmount = maxAmount;
        this.successful = successful;
    }

    @Override
    public void run() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int accountCount = accounts.size();
        for (int attempt = 0; attempt < attempts && !Thread.currentThread().isInterrupted(); attempt++) {
            int source = random.nextInt(accountCount);
            int target = random.nextInt(accountCount - 1);
            if (target >= source) {
                target++;
            }
            long amount = random.nextLong(maxAmount) + 1;
            try {
                bank.transfer(accounts.get(source).getId(), accounts.get(target).getId(), amount);
                successful.incrementAndGet();
            } catch (IllegalArgumentException rejected) {
                // Банк уже зафиксировал причину отказа. Следующая попытка независима.
            }
        }
    }
}
