import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class Bank {
    private final ConcurrentHashMap<Integer, Account> accounts = new ConcurrentHashMap<>();
    private final AtomicInteger lastId = new AtomicInteger();

    private final TransactionLogger logger;

    public Bank() {
        this(null);
    }

    public Bank(TransactionLogger logger) {
        this.logger = logger;
    }

    public Account createAccount(long initialBalance) {
        Account account;
        try {
            if (initialBalance < 0) {
                throw new IllegalArgumentException("Начальный баланс не может быть отрицательным");
            }
            int id = lastId.updateAndGet(previous -> {
                if (previous == Integer.MAX_VALUE) {
                    throw new IllegalArgumentException("Исчерпаны номера счетов");
                }
                return previous + 1;
            });
            account = new Account(id, initialBalance);
            accounts.put(id, account);
        } catch (IllegalArgumentException exception) {
            log("Создание счёта", null, null, initialBalance, exception.getMessage());
            throw exception;
        }
        log("Создание счёта", account.getId(), null, initialBalance, null);
        return account;
    }

    public List<Account> getAccounts() {
        return accounts.values().stream()
                .sorted(Comparator.comparingInt(Account::getId))
                .toList();
    }

    public void deposit(int accountId, long amount) {
        perform("Пополнение", accountId, null, amount, () -> requireAccount(accountId).credit(amount));
    }

    public void withdraw(int accountId, long amount) {
        perform("Снятие", accountId, null, amount, () -> requireAccount(accountId).debit(amount));
    }

    public void transfer(int sourceId, int targetId, long amount) {
        perform("Перевод", sourceId, targetId, amount, () -> {
            if (sourceId == targetId) {
                throw new IllegalArgumentException("Нельзя перевести средства на тот же счёт");
            }
            requireAccount(sourceId).transferTo(requireAccount(targetId), amount);
        });
    }

    private void perform(String operation, int accountId, Integer targetId, long amount, Runnable action) {
        try {
            requirePositive(amount);
            action.run();
        } catch (IllegalArgumentException exception) {
            log(operation, accountId, targetId, amount, exception.getMessage());
            throw exception;
        }
        log(operation, accountId, targetId, amount, null);
    }

    private void log(String operation, Integer accountId, Integer targetId, long amount, String rejectionReason) {
        if (logger != null) {
            logger.log(new Transaction(OffsetDateTime.now(), Thread.currentThread().getName(),
                    operation, accountId, targetId, amount, rejectionReason));
        }
    }

    private Account requireAccount(int id) {
        Account account = accounts.get(id);
        if (account == null) {
            throw new IllegalArgumentException("Счёт №" + id + " не найден");
        }
        return account;
    }

    private static void requirePositive(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Сумма должна быть положительной");
        }
    }
}
