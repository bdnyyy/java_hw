import java.util.concurrent.locks.ReentrantLock;

public final class Account {
    private final int id;
    private final ReentrantLock lock = new ReentrantLock();
    private long balance;

    Account(int id, long initialBalance) {
        this.id = id;
        this.balance = initialBalance;
    }

    public int getId() {
        return id;
    }

    public long getBalance() {
        lock.lock();
        try {
            return balance;
        } finally {
            lock.unlock();
        }
    }

    void credit(long amount) {
        lock.lock();
        try {
            creditLocked(amount);
        } finally {
            lock.unlock();
        }
    }

    void debit(long amount) {
        lock.lock();
        try {
            requireFunds(amount);
            balance -= amount;
        } finally {
            lock.unlock();
        }
    }

    void transferTo(Account target, long amount) {
        Account first = id < target.id ? this : target;
        Account second = first == this ? target : this;
        first.lock.lock();
        try {
            second.lock.lock();
            try {
                requireFunds(amount);
                target.creditLocked(amount);
                balance -= amount;
            } finally {
                second.lock.unlock();
            }
        } finally {
            first.lock.unlock();
        }
    }

    private void creditLocked(long amount) {
        if (amount > Long.MAX_VALUE - balance) {
            throw new IllegalArgumentException("Превышен максимальный баланс счёта");
        }
        balance += amount;
    }

    private void requireFunds(long amount) {
        if (amount > balance) {
            throw new IllegalArgumentException("Недостаточно средств");
        }
    }
}
