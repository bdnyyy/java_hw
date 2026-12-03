import java.math.BigInteger;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

final class TransactionTask implements Runnable {
    private static final BankSimulation.Operation[] OPERATIONS = BankSimulation.Operation.values();

    private final Bank bank;
    private final List<Account> accounts;
    private final int attempts;
    private final long maxAmount;
    private final BankSimulation.Mode mode;
    private final Map<BankSimulation.Operation, BankSimulation.OperationStats> statistics =
            new EnumMap<>(BankSimulation.Operation.class);

    TransactionTask(Bank bank, List<Account> accounts, int attempts, long maxAmount, BankSimulation.Mode mode) {
        this.bank = bank;
        this.accounts = accounts;
        this.attempts = attempts;
        this.maxAmount = maxAmount;
        this.mode = mode;
    }

    Map<BankSimulation.Operation, BankSimulation.OperationStats> statistics() {
        return statistics;
    }

    @Override
    public void run() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < attempts && !Thread.currentThread().isInterrupted(); attempt++) {
            BankSimulation.Operation operation = mode == BankSimulation.Mode.TRANSFERS_ONLY
                    ? BankSimulation.Operation.TRANSFER : OPERATIONS[random.nextInt(OPERATIONS.length)];
            int source = random.nextInt(accounts.size());
            long amount = random.nextLong(maxAmount) + 1;
            BankSimulation.OperationStats outcome;
            try {
                execute(operation, source, amount, random);
                BigInteger externalAmount = operation == BankSimulation.Operation.TRANSFER
                        ? BigInteger.ZERO : BigInteger.valueOf(amount);
                outcome = new BankSimulation.OperationStats(1, 0, externalAmount);
            } catch (IllegalArgumentException rejected) {
                // Банк уже записал причину отказа в журнал.
                outcome = new BankSimulation.OperationStats(0, 1, BigInteger.ZERO);
            }
            statistics.merge(operation, outcome, BankSimulation.OperationStats::plus);
        }
    }

    private void execute(BankSimulation.Operation operation, int source, long amount, ThreadLocalRandom random) {
        int sourceId = accounts.get(source).getId();
        switch (operation) {
            case DEPOSIT -> bank.deposit(sourceId, amount);
            case WITHDRAWAL -> bank.withdraw(sourceId, amount);
            case TRANSFER -> {
                int target = random.nextInt(accounts.size() - 1);
                if (target >= source) {
                    target++;
                }
                bank.transfer(sourceId, accounts.get(target).getId(), amount);
            }
        }
    }
}
