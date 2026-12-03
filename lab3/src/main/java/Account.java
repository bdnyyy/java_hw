public final class Account {
    private final int id;
    private long balance;

    Account(int id, long initialBalance) {
        this.id = id;
        this.balance = initialBalance;
    }

    public int getId() {
        return id;
    }

    public long getBalance() {
        return balance;
    }

    void credit(long amount) {
        if (amount > Long.MAX_VALUE - balance) {
            throw new IllegalArgumentException("Превышен максимальный баланс счёта");
        }
        balance += amount;
    }

    void debit(long amount) {
        if (amount > balance) {
            throw new IllegalArgumentException("Недостаточно средств");
        }
        balance -= amount;
    }

    void transferTo(Account target, long amount) {
        if (amount > balance) {
            throw new IllegalArgumentException("Недостаточно средств");
        }
        target.credit(amount);
        balance -= amount;
    }
}
