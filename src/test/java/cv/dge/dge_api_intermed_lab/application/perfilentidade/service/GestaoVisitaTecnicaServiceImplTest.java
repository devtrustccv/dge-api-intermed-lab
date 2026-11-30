package cv.dge.dge_api_intermed_lab.application.perfilentidade.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.visita.VisitaTecnicaDetalheResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.visita.VisitaTecnicaValidacaoRequest;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilentidade.repository.GestaoVisitaTecnicaRepository;
import cv.dge.dge_api_intermed_lab.support.EmpregoDominioTestFixture;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class GestaoVisitaTecnicaServiceImplTest {

    private static final Integer VISITA_ID = 10;
    private static final Integer ENTIDADE_ID = 40;
    private static final LocalDateTime NOVA_DATA = LocalDateTime.of(2026, 12, 7, 11, 0);

    @Mock
    private GestaoVisitaTecnicaRepository visitaRepository;

    @ParameterizedTest
    @MethodSource("cenariosPodeValidar")
    void deveIndicarSeAVisitaPodeSerValidada(
            String estado,
            String agendadoPor,
            LocalDateTime novaData,
            boolean esperado
    ) {
        GestaoVisitaTecnicaServiceImpl service = criarService();
        when(visitaRepository.buscarPorId(VISITA_ID, ENTIDADE_ID))
                .thenReturn(Optional.of(visita(estado, agendadoPor, novaData)));

        VisitaTecnicaDetalheResponse resultado = service.buscarPorId(VISITA_ID, ENTIDADE_ID);

        assertThat(resultado.podeValidar()).isEqualTo(esperado);
    }

    @Test
    void deveValidarVisitaPendenteAgendadaPelaEntidadeQuandoExistePropostaDeNovaData() {
        GestaoVisitaTecnicaServiceImpl service = criarService();
        VisitaTecnicaDetalheResponse visita = visita("PENDENTE", "ENTIDADE_ACOLHEDORA", NOVA_DATA);
        when(visitaRepository.buscarPorId(VISITA_ID, ENTIDADE_ID))
                .thenReturn(Optional.of(visita));

        service.validar(
                VISITA_ID,
                ENTIDADE_ID,
                new VisitaTecnicaValidacaoRequest("DEFERIR", null, null, "utilizador")
        );

        verify(visitaRepository).validar(
                VISITA_ID,
                ENTIDADE_ID,
                "AGENDADO",
                NOVA_DATA,
                null,
                "utilizador"
        );
    }

    @Test
    void naoDeveValidarVisitaAgendadaPelaEntidadeSemPropostaDeNovaData() {
        GestaoVisitaTecnicaServiceImpl service = criarService();
        when(visitaRepository.buscarPorId(VISITA_ID, ENTIDADE_ID))
                .thenReturn(Optional.of(visita("PENDENTE", "ENTIDADE_ACOLHEDORA", null)));

        assertThatThrownBy(() -> service.validar(
                VISITA_ID,
                ENTIDADE_ID,
                new VisitaTecnicaValidacaoRequest("DEFERIR", null, null, "utilizador")
        ))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("ainda não possui uma proposta de nova data");

        verify(visitaRepository, never()).validar(
                VISITA_ID,
                ENTIDADE_ID,
                "AGENDADO",
                null,
                null,
                "utilizador"
        );
    }

    private GestaoVisitaTecnicaServiceImpl criarService() {
        return new GestaoVisitaTecnicaServiceImpl(EmpregoDominioTestFixture.criar(), visitaRepository);
    }

    private static Stream<Arguments> cenariosPodeValidar() {
        return Stream.of(
                Arguments.of("PENDENTE", "CEFP", null, true),
                Arguments.of("PENDENTE", "ENTIDADE_ACOLHEDORA", NOVA_DATA, true),
                Arguments.of("PENDENTE", "ENTIDADE_ACOLHEDORA", null, false),
                Arguments.of("AGENDADO", "CEFP", null, false),
                Arguments.of("REALIZADO", "CEFP", null, false),
                Arguments.of("PENDENTE", "OUTRO", NOVA_DATA, false)
        );
    }

    private static VisitaTecnicaDetalheResponse visita(
            String estado,
            String agendadoPor,
            LocalDateTime novaData
    ) {
        return new VisitaTecnicaDetalheResponse(
                VISITA_ID,
                ENTIDADE_ID,
                LocalDate.of(2026, 11, 30),
                "Visitante",
                LocalTime.of(9, 0),
                LocalTime.of(10, 0),
                null,
                "Objetivos",
                agendadoPor,
                null,
                7,
                "CEFP",
                estado,
                null,
                List.of(),
                novaData,
                null,
                null,
                null,
                null,
                List.of(),
                null,
                null,
                null,
                null,
                LocalDateTime.of(2026, 11, 30, 8, 0),
                "utilizador",
                null,
                null
        );
    }
}
