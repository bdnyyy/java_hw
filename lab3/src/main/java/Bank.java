import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class Bank {
    private final ConcurrentHashMap<Integer, Account> accounts = new ConcurrentHashMap<>();
    private final AtomicInteger lastId = new AtomicInteger();

    public Account createAccount(long initialBalance) {
        if (initialBalance < 0) {
            throw new IllegalArgumentException("Начальный баланс не может быть отрицательным");
        }
        int id = lastId.updateAndGet(previous -> {
            if (previous == Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Исчерпаны номера счетов");
            }
            return previous + 1;
        });
        Account account = new Account(id, initialBalance);
        accounts.put(account.getId(), account);
        return account;
    }

    public List<Account> getAccounts() {
        return accounts.values().stream()
                .sorted(Comparator.comparingInt(Account::getId))
                .toList();
    }

    public void deposit(int accountId, long amount) {
        requirePositive(amount);
        requireAccount(accountId).credit(amount);
    }

    public void withdraw(int accountId, long amount) {
        requirePositive(amount);
        requireAccount(accountId).debit(amount);
    }

    public void transfer(int sourceId, int targetId, long amount) {
        requirePositive(amount);
        if (sourceId == targetId) {
            throw new IllegalArgumentException("Нельзя перевести средства на тот же счёт");
        }
        requireAccount(sourceId).transferTo(requireAccount(targetId), amount);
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
