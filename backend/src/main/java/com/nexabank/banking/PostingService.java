package com.nexabank.banking;

import com.nexabank.auth.AuthService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostingService {
    private final JdbcTemplate db;
    private final AuthService auth;
    private static final String CASH = "000000000000";

    PostingService(JdbcTemplate db, AuthService auth) {
        this.db = db;
        this.auth = auth;
    }

    public record Order(UUID key, String account, String destination, BigDecimal amount, UUID original) {}
    public record Receipt(UUID reference, String type, String amount) {}
    private record Account(UUID id, UUID owner, String number, BigDecimal balance) {}
    static class Declined extends RuntimeException {
        final UUID actor;
        Declined(UUID actor, String message) { super(message); this.actor = actor; }
    }

    @Transactional
    public Receipt post(String email, String type, Order order) {
        UUID actor = switch (type) {
            case "TRANSFER" -> auth.customer(email).id();
            case "DEPOSIT","WITHDRAWAL" -> auth.employee(email).id();
            case "REVERSAL" -> auth.admin(email).id();
            default -> throw new IllegalArgumentException();
        };
        boolean reverse = type.equals("REVERSAL");
        if (order.key()==null || reverse != (order.original()!=null)) throw new IllegalArgumentException();
        if (reverse) {
            if (order.account()!=null || order.amount()!=null || order.destination()!=null)
                throw new IllegalArgumentException();
        } else {
            validateNumber(order.account());
            if (type.equals("TRANSFER")) validateNumber(order.destination());
            else if (order.destination()!=null) throw new IllegalArgumentException();
            validateAmount(order.amount());
        }
        // Serialize retries for one actor before examining the idempotency key.
        db.queryForObject("select id from users where id=? for no key update", UUID.class, actor);
        String hash = db.queryForObject("select encode(sha256(convert_to(?, 'UTF8')), 'hex')",
            String.class, type+"|"+order.account()+"|"+order.destination()+"|"+
                (reverse ? order.original() : order.amount().setScale(2).toPlainString()));
        var prior = db.queryForList("select * from transactions where actor_id=? and idempotency_key=?",actor,order.key());
        if (!prior.isEmpty()) {
            var row = prior.getFirst();
            if (!hash.equals(row.get("request_hash"))) throw new Declined(actor,"Request key already used.");
            return new Receipt((UUID)row.get("reference"),type,row.get("amount").toString());
        }

        String source = type.equals("DEPOSIT") ? CASH : order.account();
        String target = type.equals("TRANSFER") ? order.destination() : type.equals("DEPOSIT") ? order.account() : CASH;
        BigDecimal amount = order.amount();
        UUID original = null;
        if (reverse) {
            var rows = db.queryForList("""
                select t.id,t.amount,s.number as src,d.number as dest from transactions t
                join bank_accounts s on s.id=t.source_id join bank_accounts d on d.id=t.destination_id
                where t.reference=? and t.type<>'REVERSAL'
                """,order.original());
            if (rows.isEmpty()) throw new Declined(actor,"Original posting unavailable.");
            var row = rows.getFirst();
            original = (UUID)row.get("id");
            source = (String)row.get("dest");
            target = (String)row.get("src");
            amount = (BigDecimal)row.get("amount");
        }
        var accounts = db.query("""
            select id,customer_id,number,balance from bank_accounts
            where number in (?,?) and status='ACTIVE' and currency='INR' order by id for no key update
            """,(r,i)->new Account(r.getObject(1,UUID.class),r.getObject(2,UUID.class),
                r.getString(3),r.getBigDecimal(4)), source,target);
        if (accounts.size()!=2) throw new Declined(actor,"Choose two distinct, active endpoints.");
        boolean first = accounts.getFirst().number().equals(source);
        Account debit = accounts.get(first ? 0 : 1), credit = accounts.get(first ? 1 : 0);
        if (type.equals("TRANSFER") && (!actor.equals(debit.owner()) || db.queryForList("""
            select id from beneficiaries where customer_id=? and destination_id=? and status='APPROVED' for share
            """,actor,credit.id()).isEmpty()))
            throw new Declined(actor,"Use your own account and an approved beneficiary.");
        if (reverse && Boolean.TRUE.equals(db.queryForObject(
            "select exists(select from transactions where reversal_of=?)",Boolean.class,original)))
            throw new Declined(actor,"Already reversed.");
        if (debit.owner()!=null && debit.balance().compareTo(amount)<0)
            throw new Declined(actor,"Insufficient simulated funds.");

        if (!reverse && debit.owner()!=null)
            db.queryForObject("select user_id from customer_profiles where user_id=? for no key update",UUID.class,debit.owner());
        OffsetDateTime time = db.queryForObject("select clock_timestamp()",OffsetDateTime.class);
        if (!reverse) checkLimits(actor,debit.owner(),type,amount,time);
        UUID id = UUID.randomUUID(), reference = UUID.randomUUID();
        db.update("""
            insert into transactions(id,reference,actor_id,idempotency_key,request_hash,type,
              source_id,destination_id,amount,reversal_of,created_at) values(?,?,?,?,?,?,?,?,?,?,?)
            """,id,reference,actor,order.key(),hash,type,debit.id(),credit.id(),amount,original,time);
        leg(id,debit,amount,true);
        leg(id,credit,amount,false);
        if (!reverse && amount.compareTo(BigDecimal.valueOf(25000))>=0)
            db.update("insert into suspicious_activity_alerts(transaction_id,rule) values(?,'Amount at least INR 25,000')",id);
        db.update("insert into audit_logs(actor_id,action,resource_id) values(?,?,?)",actor,type,reference.toString());
        return new Receipt(reference,type,amount.setScale(2).toPlainString());
    }

    static void validateAmount(BigDecimal amount) {
        if (amount==null || amount.signum()<=0 || amount.scale()>2 || amount.scale() < -16
                || amount.precision()-amount.scale()>17) throw new IllegalArgumentException();
    }

    private static void validateNumber(String number) {
        if (number==null || !number.matches("[0-9]{12}") || CASH.equals(number)) throw new IllegalArgumentException();
    }

    private void checkLimits(UUID actor, UUID owner, String type, BigDecimal amount, OffsetDateTime time) {
        var limits = db.queryForMap("select * from transaction_limits where currency='INR' for share");
        if (amount.compareTo((BigDecimal)limits.get("per_transaction"))>0)
            throw new Declined(actor,"Per-transaction limit exceeded.");
        if (owner==null) return;
        var used = db.queryForMap("""
            select count(*) as n, coalesce(sum(amount) filter (where type=?),0) as total
            from transactions t join bank_accounts a on a.id=t.source_id
            where a.customer_id=? and type in ('TRANSFER','WITHDRAWAL')
              and t.created_at>=date_trunc('day',?::timestamptz,'UTC')
            """,type,owner,time);
        String cap = type.equals("TRANSFER") ? "daily_transfer" : "daily_withdrawal";
        if ((Long)used.get("n") >= (Integer)limits.get("daily_count") ||
                amount.add((BigDecimal)used.get("total")).compareTo((BigDecimal)limits.get(cap))>0)
            throw new Declined(actor,"Daily customer limit exceeded.");
    }

    private void leg(UUID id, Account account, BigDecimal amount, boolean debit) {
        BigDecimal balance = debit ? account.balance().subtract(amount) : account.balance().add(amount);
        db.update("update bank_accounts set balance=?,version=version+1,updated_at=clock_timestamp() where id=?",
            balance,account.id());
        String side = debit ? "DEBIT" : "CREDIT";
        db.update("insert into ledger_entries(transaction_id,account_id,amount,side,balance_after) values(?,?,?,?,?)",
            id,account.id(),amount,side,balance);
        if (account.owner()!=null)
            db.update("insert into notifications(user_id,transaction_id,message) values(?,?,?)",account.owner(),id,
                side+" INR "+amount.setScale(2).toPlainString()+" · "+account.number());
    }
}
