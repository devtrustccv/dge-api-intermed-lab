package cv.dge.dge_api_intermed_lab.application.perfilcandidato.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cv.dge.dge_api_intermed_lab.application.document.dto.DocRelacaoDTO;
import cv.dge.dge_api_intermed_lab.application.document.service.ComboboxService;
import cv.dge.dge_api_intermed_lab.application.document.service.DocumentService;
import cv.dge.dge_api_intermed_lab.application.geografia.service.GlobalGeografiaService;
import cv.dge.dge_api_intermed_lab.application.perfilcandidato.dto.candidatura.CandidaturaVagaRequest;
import cv.dge.dge_api_intermed_lab.application.perfilcandidato.dto.vaga.ConsultaVagaFiltro;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilcandidato.repository.ConsultaVagaRepository;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilcandidato.repository.ConsultaVagaRepository.OfertaDetalhe;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilcandidato.repository.ConsultaVagaRepository.OfertaResumo;
import cv.dge.dge_api_intermed_lab.support.EmpregoDominioTestFixture;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ConsultaVagaServiceImplTest {

    @Mock
    private ConsultaVagaRepository vagaRepository;

    @Mock
    private DocumentService documentService;

    @Mock
    private ComboboxService comboboxService;

    @Mock
    private GlobalGeografiaService globalGeografiaService;

    private ConsultaVagaServiceImpl service;

    @BeforeEach
    void configurarDocumentos() {
        service = new ConsultaVagaServiceImpl(
                EmpregoDominioTestFixture.criar(),
                vagaRepository,
                documentService,
                comboboxService,
                globalGeografiaService
        );
        ReflectionTestUtils.setField(service, "appCodeDocumento", "interm_laboral");
        ReflectionTestUtils.setField(service, "estadoDocumento", "A");
        ReflectionTestUtils.setField(
                service,
                "tipoRelacaoDocumento",
                "EMPREGO_T_CANDIDATURA_OFERTA"
        );
        ReflectionTestUtils.setField(service, "tipoCurriculoIdConfigurado", "");
        ReflectionTestUtils.setField(service, "tipoOutroIdConfigurado", "");
    }

    @Test
    void deveEnviarIdsNumericosECaminhosSegurosParaOServicoDocumental() {
        Integer ofertaId = 22;
        Long pessoaId = 123456L;
        Integer candidaturaId = 77;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaDisponivel(ofertaId)));
        when(vagaRepository.buscarUltimaCandidatura(pessoaId)).thenReturn(Optional.empty());
        when(vagaRepository.buscarNomePessoa(pessoaId)).thenReturn(Optional.of("Kevin Sousa"));
        when(vagaRepository.inserirCandidatura(any(), any(), any(), any(), any(), any()))
                .thenReturn(candidaturaId);
        when(comboboxService.listarDocumentosAtivos()).thenReturn(List.of(
                tipoDocumento(15, "Currículo Vitae"),
                tipoDocumento(16, "Outros documentos")
        ));
        when(documentService.save(any(DocRelacaoDTO.class))).thenAnswer(invocacao ->
                invocacao.getArgument(0, DocRelacaoDTO.class).getPath()
        );
        when(documentService.gerarLinkPublico(any())).thenAnswer(invocacao ->
                "https://documentos.test/?path=" + invocacao.getArgument(0, String.class)
        );

        MockMultipartFile curriculo = new MockMultipartFile(
                "novaVersaoCv",
                "Kevin Sousa.pdf",
                "application/pdf",
                "cv".getBytes()
        );
        MockMultipartFile outro = new MockMultipartFile(
                "outrosDocumentos",
                "Diploma final.pdf",
                "application/pdf",
                "diploma".getBytes()
        );

        service.candidatar(
                ofertaId,
                pessoaId,
                new CandidaturaVagaRequest("LICENCIATURA", "Programação", "kevin@dge.cv"),
                curriculo,
                List.of(outro)
        );

        ArgumentCaptor<DocRelacaoDTO> captor = ArgumentCaptor.forClass(DocRelacaoDTO.class);
        verify(documentService, times(2)).save(captor.capture());
        List<DocRelacaoDTO> enviados = captor.getAllValues();

        assertThat(enviados.get(0).getIdTpDoc()).isEqualTo("15");
        assertThat(enviados.get(1).getIdTpDoc()).isEqualTo("16");
        assertThat(enviados.get(0).getPath()).isEqualTo(
                caminhoEsperado(candidaturaId, "CURRICULO_VITAE-1-Kevin_Sousa.pdf")
        );
        assertThat(enviados.get(1).getPath()).isEqualTo(
                caminhoEsperado(candidaturaId, "OUTRO_DOCUMENTO-1-Diploma_final.pdf")
        );
        assertThat(enviados.get(0).getPath()).isNotEqualTo(enviados.get(1).getPath());
        verify(vagaRepository).atualizarAnexos(org.mockito.Mockito.eq(candidaturaId), any());
    }

    @Test
    void deveGuardarDocumentosSemTipoDocumentalConfiguradoOuEncontrado() {
        Integer ofertaId = 23;
        Long pessoaId = 123456L;
        Integer candidaturaId = 78;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaDisponivel(ofertaId)));
        when(vagaRepository.buscarUltimaCandidatura(pessoaId)).thenReturn(Optional.empty());
        when(vagaRepository.buscarNomePessoa(pessoaId)).thenReturn(Optional.of("Kevin Sousa"));
        when(vagaRepository.inserirCandidatura(any(), any(), any(), any(), any(), any()))
                .thenReturn(candidaturaId);
        when(comboboxService.listarDocumentosAtivos()).thenReturn(List.of());
        when(documentService.save(any(DocRelacaoDTO.class))).thenAnswer(invocacao ->
                invocacao.getArgument(0, DocRelacaoDTO.class).getPath()
        );
        when(documentService.gerarLinkPublico(any())).thenAnswer(invocacao ->
                "https://documentos.test/?path=" + invocacao.getArgument(0, String.class)
        );
        MockMultipartFile curriculo = new MockMultipartFile(
                "novaVersaoCV",
                "Kevin Sousa.pdf",
                "application/pdf",
                "cv".getBytes()
        );
        MockMultipartFile outro = new MockMultipartFile(
                "outroDocumentos",
                "Diploma.pdf",
                "application/pdf",
                "diploma".getBytes()
        );

        var resultado = service.candidatar(
                ofertaId,
                pessoaId,
                new CandidaturaVagaRequest("LICENCIATURA", "Programação", "kevin@dge.cv"),
                curriculo,
                List.of(outro)
        );

        assertThat(resultado.curriculumVitae()).isNotNull();
        assertThat(resultado.outrosDocumentos()).hasSize(1);
        ArgumentCaptor<DocRelacaoDTO> captor = ArgumentCaptor.forClass(DocRelacaoDTO.class);
        verify(documentService, times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .allSatisfy(documento -> assertThat(documento.getIdTpDoc()).isNull());
    }

    @Test
    void devePermitirCandidaturaSemCurriculoNemOutrosDocumentos() {
        Integer ofertaId = 23;
        Long pessoaId = 123456L;
        Integer candidaturaId = 78;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaDisponivel(ofertaId)));
        when(vagaRepository.buscarUltimaCandidatura(pessoaId)).thenReturn(Optional.empty());
        when(vagaRepository.buscarNomePessoa(pessoaId)).thenReturn(Optional.of("Kevin Sousa"));
        when(vagaRepository.inserirCandidatura(any(), any(), any(), any(), any(), any()))
                .thenReturn(candidaturaId);

        var resultado = service.candidatar(
                ofertaId,
                pessoaId,
                new CandidaturaVagaRequest("LICENCIATURA", "Programação", "kevin@dge.cv"),
                null,
                null
        );

        assertThat(resultado.id()).isEqualTo(candidaturaId);
        assertThat(resultado.curriculumVitae()).isNull();
        assertThat(resultado.outrosDocumentos()).isEmpty();
        verify(comboboxService, never()).listarDocumentosAtivos();
        verify(documentService, never()).save(any());

        ArgumentCaptor<Object> anexosCaptor = ArgumentCaptor.forClass(Object.class);
        verify(vagaRepository).atualizarAnexos(
                org.mockito.Mockito.eq(candidaturaId),
                anexosCaptor.capture()
        );
        assertThat(anexosCaptor.getValue()).isInstanceOfSatisfying(Map.class, anexos -> {
            assertThat(anexos.get("curriculumVitae")).isNull();
            assertThat(anexos.get("outrosDocumentos")).isEqualTo(List.of());
        });
    }

    @Test
    void devePermitirCandidaturaQuandoNomeDaPessoaNaoForEncontrado() {
        Integer ofertaId = 24;
        Long pessoaId = 123456L;
        Integer candidaturaId = 79;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaDisponivel(ofertaId)));
        when(vagaRepository.buscarUltimaCandidatura(pessoaId)).thenReturn(Optional.empty());
        when(vagaRepository.buscarNomePessoa(pessoaId)).thenReturn(Optional.empty());
        when(vagaRepository.inserirCandidatura(any(), any(), any(), any(), any(), any()))
                .thenReturn(candidaturaId);

        var resultado = service.candidatar(
                ofertaId,
                pessoaId,
                new CandidaturaVagaRequest("LICENCIATURA", "Programação", "kevin@dge.cv"),
                null,
                null
        );

        assertThat(resultado.id()).isEqualTo(candidaturaId);
        assertThat(resultado.nomeCandidato()).isNull();
        verify(vagaRepository).inserirCandidatura(
                org.mockito.Mockito.eq(pessoaId),
                org.mockito.ArgumentMatchers.isNull(),
                any(),
                any(),
                any(),
                any()
        );
    }

    @Test
    void deveBloquearCandidaturaQuandoNumeroDeVagasNaoFoiInformado() {
        Integer ofertaId = 25;
        Long pessoaId = 123456L;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaComNumeroVagas(ofertaId, null)));

        var resultado = service.buscarPorId(ofertaId, pessoaId);

        assertThat(resultado.podeCandidatar()).isFalse();
        assertThat(resultado.motivoIndisponibilidade())
                .isEqualTo("A quantidade de vagas desta oferta não foi informada.");
    }

    @Test
    void detalheDaOfertaDoJovemDeveConterOsDadosBaseDoPerfilEmpresa() {
        Integer ofertaId = 25;
        Long pessoaId = 123456L;
        when(vagaRepository.buscarOferta(ofertaId, pessoaId))
                .thenReturn(Optional.of(ofertaDisponivel(ofertaId)));

        var resultado = service.buscarPorId(ofertaId, pessoaId);

        assertThat(resultado.entidadeNif()).isEqualTo("012345678");
        assertThat(resultado.idCefp()).isEqualTo(7);
        assertThat(resultado.orientadorId()).isEqualTo(11);
        assertThat(resultado.orientadorDenominacao()).isEqualTo("Orientador Teste");
        assertThat(resultado.coordenadorId()).isEqualTo(12);
        assertThat(resultado.coordenadorDenominacao()).isEqualTo("Coordenador Teste");
        assertThat(resultado.coordenadorEmail()).isEqualTo("coordenador@teste.cv");
        assertThat(resultado.coordenadorTelefone()).isEqualTo("9999999");
        assertThat(resultado.editavel()).isTrue();
        assertThat(resultado.dateCreate()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
        assertThat(resultado.userCreate()).isEqualTo("criador");
    }

    @Test
    void deveListarVagasPorEntidade() {
        when(vagaRepository.listar(any())).thenReturn(List.of());

        var resultado = service.listar(new ConsultaVagaFiltro(
                null,
                40,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        ));

        assertThat(resultado.totalOfertas()).isZero();
        verify(vagaRepository).listar(org.mockito.ArgumentMatchers.argThat(filtro ->
                Integer.valueOf(40).equals(filtro.entidadeId())
        ));
    }

    @Test
    void deveListarTodasAsVagasQuandoEntidadeIdNaoForInformado() {
        ConsultaVagaFiltro filtro = new ConsultaVagaFiltro(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        when(vagaRepository.listar(any())).thenReturn(List.of());

        var resultado = service.listar(filtro);

        assertThat(resultado.totalOfertas()).isZero();
        verify(vagaRepository).listar(org.mockito.ArgumentMatchers.argThat(item -> item.entidadeId() == null));
    }

    @Test
    void deveFiltrarIlhaEConcelhoPelasDescricoes() {
        when(vagaRepository.listar(any())).thenReturn(List.of(new OfertaResumo(
                22,
                "Programador",
                "OFERTA_EMPREGO",
                "1",
                "11",
                2,
                40,
                "Empresa XPTO",
                "REF-22",
                "ATIVA",
                LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 9, 30),
                false
        )));
        when(globalGeografiaService.buscarNomePorCodigo("1")).thenReturn(Optional.of("Santiago"));
        when(globalGeografiaService.buscarNomePorCodigo("11")).thenReturn(Optional.of("Praia"));

        var resultado = service.listar(new ConsultaVagaFiltro(
                null,
                null,
                "Empresa XPTO",
                "Santiago",
                "Praia",
                null,
                "REF-22",
                null,
                null,
                null
        ));

        assertThat(resultado.ofertas()).hasSize(1);
        assertThat(resultado.ofertas().get(0).ilhaDesc()).isEqualTo("Santiago");
        assertThat(resultado.ofertas().get(0).concelhoDesc()).isEqualTo("Praia");
        verify(vagaRepository).listar(org.mockito.ArgumentMatchers.argThat(item ->
                "Empresa XPTO".equals(item.entidade())
                        && item.ilha() == null
                        && item.concelho() == null
        ));
    }

    @Test
    void deveFiltrarOfertasPelaSituacaoCalculada() {
        when(vagaRepository.listar(any())).thenReturn(List.of(new OfertaResumo(
                22,
                "Programador",
                "OFERTA_EMPREGO",
                "1",
                "11",
                2,
                40,
                "Empresa XPTO",
                "REF-22",
                "ATIVA",
                LocalDate.of(2026, 9, 1),
                LocalDate.now().plusDays(2),
                false
        )));
        when(globalGeografiaService.buscarNomePorCodigo("1")).thenReturn(Optional.of("Santiago"));
        when(globalGeografiaService.buscarNomePorCodigo("11")).thenReturn(Optional.of("Praia"));

        var resultado = service.listar(new ConsultaVagaFiltro(
                null, null, null, null, null, null, null, null, null, null, "A_TERMINAR"
        ));

        assertThat(resultado.ofertas()).singleElement().satisfies(oferta ->
                assertThat(oferta.situacao()).isEqualTo("A_TERMINAR")
        );
    }

    private Map<String, Object> tipoDocumento(Integer id, String descricao) {
        Map<String, Object> tipo = new LinkedHashMap<>();
        tipo.put("id", id);
        tipo.put("tipo_documento_desc", descricao);
        return tipo;
    }

    private String caminhoEsperado(Integer candidaturaId, String ficheiro) {
        return "interm_laboral/"
                + LocalDateTime.now().getYear()
                + "/modulos/EMPREGO_T_CANDIDATURA_OFERTA/"
                + candidaturaId
                + "/"
                + ficheiro;
    }

    private OfertaDetalhe ofertaDisponivel(Integer ofertaId) {
        return ofertaComNumeroVagas(ofertaId, 1);
    }

    private OfertaDetalhe ofertaComNumeroVagas(Integer ofertaId, Integer numVagas) {
        return new OfertaDetalhe(
                ofertaId,
                "VG-TESTE",
                "OFERTA_EMPREGO",
                "Programador",
                "Oferta de teste",
                null,
                null,
                null,
                null,
                null,
                1,
                "Empresa Teste",
                "012345678",
                7,
                null,
                null,
                numVagas,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "ST",
                "PR",
                11,
                "Orientador Teste",
                12,
                "Coordenador Teste",
                "coordenador@teste.cv",
                "9999999",
                "empresa@teste.cv",
                "9888888",
                "Observação",
                "ATIVA",
                LocalDateTime.of(2026, 12, 1, 9, 0),
                "criador",
                LocalDateTime.of(2026, 12, 1, 10, 0),
                "editor",
                false
        );
    }
}
