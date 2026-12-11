package fr.dossierfacile.common.model.das;

import fr.dossierfacile.common.entity.Tenant;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DasStudentStatementHolderTest {

    private static Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setFirstName("Angela");
        tenant.setLastName("DUBOIS");
        tenant.setFranceConnectBirthDate("1962-08-24");
        return tenant;
    }

    @Test
    void fallsBackOnTheFranceConnectIdentityWhenTheApiSendsNoIdentityBlock() {
        DasStudentStatementHolder holder = DasStudentStatementHolder.of(new DasStudentStatusData(null, List.of()), tenant());

        assertThat(holder.fullName()).isEqualTo("Angela DUBOIS");
        assertThat(holder.birthDate()).isEqualTo(LocalDate.of(1962, 8, 24));
    }

    @Test
    void prefersTheApiIdentityBlockWhenServed() {
        DasStudentStatusData data = new DasStudentStatusData(new DasStudentStatusData.Identity("Martin", "Jacques", "2004-01-01"), List.of());

        DasStudentStatementHolder holder = DasStudentStatementHolder.of(data, tenant());

        assertThat(holder.fullName()).isEqualTo("Jacques Martin");
        assertThat(holder.birthDate()).isEqualTo(LocalDate.of(2004, 1, 1));
    }

    @Test
    void unreadableBirthDateBecomesNull() {
        Tenant tenant = tenant();
        tenant.setFranceConnectBirthDate("24/08/1962");

        assertThat(DasStudentStatementHolder.of(new DasStudentStatusData(null, List.of()), tenant).birthDate()).isNull();
    }
}
