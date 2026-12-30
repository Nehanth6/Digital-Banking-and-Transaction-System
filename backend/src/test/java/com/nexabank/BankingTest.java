package com.nexabank;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.math.BigDecimal;
import com.nexabank.banking.PostingService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("dev")
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class BankingTest extends DatabaseTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    String customer=UUID.randomUUID()+"@example.test";
    String employee="employee@nexabank.test", admin="admin@nexabank.test";
    String number;

    String open(String email) {
        UUID owner=db.queryForObject("insert into users(email,password_hash,email_verified_at) values(?,'test',now()) returning id",UUID.class,email);
        db.update("insert into user_roles values(?,1)",owner);
        db.update("""
            insert into customer_profiles(user_id,full_name,phone,birth_date,address,verification_status,reviewed_by,reviewed_at)
            select ?,'Demo','1234567890','1990-01-01','Example','VERIFIED',id,now() from users where email=?
            """,owner,employee);
        return db.queryForObject("""
            insert into bank_accounts(customer_id,number,account_type,status,opened_at,reviewed_by)
            select ?,nextval('account_numbers')::text,'SAVINGS','ACTIVE',now(),id from users where email=? returning number
            """,String.class,owner,employee);
    }

    @BeforeEach void setup() { number=open(customer); }

    ResultActions call(String email,String route,Object form) throws Exception {
        String role=email.equals(employee)?"EMPLOYEE":email.equals(admin)?"ADMIN":"CUSTOMER";
        var req=form==null?get("/api/v1/"+route):post("/api/v1/"+route).with(csrf())
            .contentType("application/json").content(json.writeValueAsBytes(form));
        return mvc.perform(req.with(user(email).roles(role)));
    }

    JsonNode response(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    Map<String,Object> cash(String amount) {
        return Map.of("account",number,"key",UUID.randomUUID(),"amount",amount);
    }

    @Test void postingAndReversal() throws Exception {
        String recipient=UUID.randomUUID()+"@example.test";
        String target=open(recipient);
        var deposit=cash("25000");
        call(customer,"employee/deposits",deposit).andExpect(status().isForbidden());
        call(employee,"employee/deposits",cash("0.001")).andExpect(status().isBadRequest());
        var receipt=response(call(employee,"employee/deposits",deposit));
        assertThat(response(call(employee,"employee/deposits",deposit))).isEqualTo(receipt);
        call(employee,"employee/withdrawals",deposit).andExpect(status().isConflict());
        var order=new HashMap<>(cash("500.25"));
        order.put("destination",target);
        call(customer,"customer/transfers",order).andExpect(status().isConflict());
        call(customer,"customer/beneficiaries",Map.of("number",target,"nickname","Friend")).andExpect(status().isOk());
        String id=response(call(employee,"employee/banking",null)).at("/beneficiaries/0/id").asText();
        call(employee,"employee/beneficiaries/"+id+"/approve",Map.of()).andExpect(status().isOk());
        call(recipient,"customer/transfers",order).andExpect(status().isConflict());
        var transfer=response(call(customer,"customer/transfers",order));
        var dashboard=response(call(recipient,"customer/banking",null));
        assertThat(dashboard.at("/history/0/balance_after").asText()).isEqualTo("500.25");
        assertThat(dashboard.get("history").size()).isOne();
        assertThat(dashboard.at("/notifications/0/reference")).isEqualTo(transfer.get("reference"));
        for (int i=0;i<2;i++) call(admin,"admin/reversals",Map.of("original",transfer.get("reference"),"key",UUID.randomUUID()))
            .andExpect(status().is(i==0?200:409));
        var report=response(call(admin,"admin/banking",null));
        assertThat(report.at("/report/discrepancies").asInt()).isZero();
        assertThat(report.get("alerts").size()).isPositive();
        assertThat(response(call(recipient,"customer/banking",null)).at("/history/0/balance_after").asText()).isEqualTo("0.00");
    }

    @Test void duplicateSubmissionsRemainOnePosting() throws Exception {
        var request=cash("10.01");
        var gate=new CyclicBarrier(2);
        Callable<JsonNode> task=()->{
            gate.await(5,TimeUnit.SECONDS);
            return response(call(employee,"employee/deposits",request));
        };
        try(var pool=Executors.newFixedThreadPool(2)) {
            var one=pool.submit(task);
            var two=pool.submit(task);
            assertThat(one.get()).isEqualTo(two.get());
        }
        var history=response(call(customer,"customer/banking",null)).get("history");
        assertThat(history.size()).isOne();
        assertThat(history.at("/0/balance_after").asText()).isEqualTo("10.01");
    }

    @Test void simultaneousWithdrawals() throws Exception {
        response(call(employee,"employee/deposits",cash("100")));
        var gate=new CyclicBarrier(2);
        Callable<Integer> withdraw=()->{
            gate.await(5,TimeUnit.SECONDS);
            return call(employee,"employee/withdrawals",cash("75")).andReturn().getResponse().getStatus();
        };
        try(var pool=Executors.newFixedThreadPool(2)) {
            var one=pool.submit(withdraw);
            var two=pool.submit(withdraw);
            assertThat(List.of(one.get(),two.get())).containsExactlyInAnyOrder(200,409);
        }
        var history=response(call(customer,"customer/banking",null)).get("history");
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.at("/0/balance_after").asText()).isEqualTo("25.00");
    }

    @Test
    @WithMockUser(username="employee@nexabank.test",roles="EMPLOYEE")
    void failureAfterBothLegsRollsBackEverything(@Autowired PostingService postings,
                                                 @Autowired TransactionTemplate tx) {
        var order = new PostingService.Order(UUID.randomUUID(), number, null, new BigDecimal("30000"), null);
        var before = db.queryForList("select id,balance,version from bank_accounts order by id");
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            postings.post(employee, "DEPOSIT", order);
            assertThat(db.queryForObject("select count(*) from ledger_entries l join transactions t on t.id=l.transaction_id where t.idempotency_key=?",
                Integer.class,order.key())).isEqualTo(2);
            db.execute("select 1/0");
        })).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(db.queryForList("select id,balance,version from bank_accounts order by id")).isEqualTo(before);
        assertThat(db.queryForObject("select count(*) from transactions where idempotency_key=?",Integer.class,order.key())).isZero();
        assertThat(db.queryForObject("select count(*) from notifications n join users u on u.id=n.user_id where u.email=?",
            Integer.class,customer)).isZero();
    }

    @Test void limitsAndTicketIsolation() throws Exception {
        response(call(employee,"employee/deposits",cash("60000")));
        call(employee,"employee/withdrawals",cash("50001")).andExpect(status().isConflict());
        call(customer,"customer/tickets",Map.of("subject","Help","message","Example")).andExpect(status().isOk());
        String id=response(call(customer,"customer/banking",null)).at("/tickets/0/id").asText();
        call("customer@nexabank.test","customer/tickets/"+id+"/reply",Map.of("message","Other")).andExpect(status().isBadRequest());
        call(employee,"employee/tickets/"+id+"/reply",Map.of("message","Resolved")).andExpect(status().isOk());
        call(employee,"employee/tickets/"+id+"/close",Map.of()).andExpect(status().isOk());
        var home=response(call(customer,"customer/banking",null));
        assertThat(home.get("messages").size()).isEqualTo(2);
        assertThat(home.at("/tickets/0/status").asText()).isEqualTo("CLOSED");
    }
}
