package cv.dge.dge_api_intermed_lab.application.perfilentidade.service;

import cv.dge.dge_api_intermed_lab.application.document.service.DocumentService;
import cv.dge.dge_api_intermed_lab.application.perfilcandidato.dto.candidatura.CandidaturaDocumentoResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaAvaliacaoRequest;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaAvaliacaoResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaDetalheResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaFiltro;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaListaResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidatoDetalheResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.entrevista.EntrevistaAgendamentoRequest;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.entrevista.EntrevistaResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.entrevista.EntrevistaResultadoRequest;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.constants.EmpregoDominio;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilentidade.repository.GestaoCandidaturaRepository;
import cv.dge.dge_api_intermed_lab.infrastructure.perfilentidade.repository.GestaoCandidaturaRepository.CapacidadeOferta;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class GestaoCandidaturaServiceImpl implements GestaoCandidaturaService {

    private final EmpregoDominioService empregoDominioService;
    private static final String STATUS_TRIAGEM = "TRIAGEM";
    private static final String STATUS_APROVADO = "APROVADO";
    private static final String TIPO_OFERTA_EMPREGO = "OFERTA_EMPREGO";
    private static final String TIPO_OFERTA_ESTAGIO = "OFERTA_ESTAGIO";
    private static final String ESTADO_ENTREVISTA_PENDENTE = "PENDENTE";
    private static final String ESTADO_ENTREVISTA_REALIZADO = "REALIZADO";
    private static final String PARECER_ENTREVISTA_APROVAR = "APROVAR";
    private static final String TIPO_DOCUMENTO_CURRICULO = "CURRICULO_VITAE";
    private static final String TIPO_DOCUMENTO_OUTRO = "OUTRO_DOCUMENTO";

    private final GestaoCandidaturaRepository candidaturaRepository;
    private final DocumentService documentService;

    @Override
    @Transactional(readOnly = true)
    public List<CandidaturaListaResponse> listar(CandidaturaFiltro filtro) {
        if (filtro == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Os filtros da pesquisa de candidaturas da entidade não foram enviados.");
        }
        validarEntidade(filtro.entidadeId());
        if (filtro.dataInicio() != null && filtro.dataFim() != null
                && filtro.dataFim().isBefore(filtro.dataInicio())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A data final da pesquisa nao pode ser anterior a data inicial.");
        }
        List<CandidaturaListaResponse> candidaturas = candidaturaRepository.listar(normalizarFiltro(filtro));
        List<Integer> candidaturaIds = candidaturas.stream()
                .map(CandidaturaListaResponse::id)
                .distinct()
                .toList();
        Map<Integer, List<EntrevistaResponse>> entrevistasPorCandidatura = new LinkedHashMap<>();
        List<EntrevistaResponse> entrevistas = candidaturaRepository
                .listarEntrevistasPorCandidaturas(candidaturaIds);
        if (entrevistas != null) {
            entrevistas.stream()
                    .map(this::enriquecerEntrevista)
                    .forEach(entrevista -> entrevistasPorCandidatura
                            .computeIfAbsent(entrevista.candidaturaId(), id -> new ArrayList<>())
                            .add(entrevista));
        }
        return candidaturas.stream()
                .map(item -> enriquecerLista(
                        item,
                        List.copyOf(entrevistasPorCandidatura.getOrDefault(item.id(), List.of()))
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CandidaturaDetalheResponse buscarPorId(Integer id, Integer entidadeId) {
        validarId(id, "Não foi possível identificar a candidatura selecionada. Atualize a página e tente novamente.");
        validarEntidade(entidadeId);
        return candidaturaRepository.buscarPorId(id, entidadeId)
                .map(this::enriquecerDetalhe)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "A candidatura selecionada não foi encontrada. Atualize a página e tente novamente."));
    }

    @Override
    @Transactional
    public CandidaturaDetalheResponse avaliar(
            Integer id,
            Integer entidadeId,
            CandidaturaAvaliacaoRequest request
    ) {
        validarId(id, "Não foi possível identificar a candidatura selecionada. Atualize a página e tente novamente.");
        validarEntidade(entidadeId);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Selecione o resultado da avaliação antes de gravar.");
        }
        String utilizador = utilizadorObrigatorio(request.utilizador());
        String parecer = normalizarDominioObrigatorio(
                EmpregoDominio.DOMINIO_STATUS_CANDIDATURA,
                request.parecer(),
                "Selecione o parecer da candidatura."
        );
        if (STATUS_TRIAGEM.equals(parecer)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Selecione um parecer final para a candidatura."
            );
        }

        CandidaturaDetalheResponse atual = buscarPorId(id, entidadeId);
        validarDisponibilidadeAvaliacao(atual.tipoOferta(), atual.selecaoIefp());

        String motivoRecusa = texto(request.motivoRecusa());
        if (isRecusa(parecer) && !temTexto(motivoRecusa)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Informe o motivo da recusa da candidatura."
            );
        }

        candidaturaRepository.atualizarAvaliacao(
                id,
                entidadeId,
                parecer,
                isRecusa(parecer) ? motivoRecusa : null,
                utilizador
        );
        return buscarPorId(id, entidadeId);
    }

    @Override
    @Transactional
    public EntrevistaResponse agendarEntrevista(
            Integer candidaturaId,
            Integer entidadeId,
            EntrevistaAgendamentoRequest request
    ) {
        validarId(candidaturaId,
                "Não foi possível identificar a candidatura selecionada. Atualize a página e tente novamente.");
        validarEntidade(entidadeId);
        validarAgendamento(request);
        CandidaturaDetalheResponse candidatura = buscarPorId(candidaturaId, entidadeId);
        if (!podeAgendarEntrevista(candidatura.statusCandidatura())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A entrevista só pode ser agendada depois de a candidatura ser aprovada."
            );
        }
        EntrevistaAgendamentoRequest dados = new EntrevistaAgendamentoRequest(
                request.dataEntrevista(),
                request.horario(),
                normalizarDominioObrigatorio(
                        EmpregoDominio.DOMINIO_CANAL_ENTREVISTA,
                        request.canal(),
                        "Selecione a modalidade da entrevista."
                ),
                textoObrigatorio(request.localEntrevista(), "Informe o local ou o acesso da entrevista."),
                utilizadorObrigatorio(request.utilizador())
        );
        Integer entrevistaId = candidaturaRepository.inserirEntrevista(
                candidaturaId,
                candidatura,
                dados,
                ESTADO_ENTREVISTA_PENDENTE
        );
        return buscarEntrevistaObrigatoria(candidaturaId, entrevistaId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EntrevistaResponse> listarEntrevistas(
            Integer candidaturaId,
            Integer entidadeId,
            String search
    ) {
        validarId(candidaturaId,
                "Não foi possível identificar a candidatura selecionada. Atualize a página e tente novamente.");
        validarEntidade(entidadeId);
        buscarPorId(candidaturaId, entidadeId);
        return candidaturaRepository.listarEntrevistas(candidaturaId, texto(search)).stream()
                .map(this::enriquecerEntrevista)
                .toList();
    }

    @Override
    @Transactional
    public EntrevistaResponse registarResultadoEntrevista(
            Integer candidaturaId,
            Integer entrevistaId,
            Integer entidadeId,
            EntrevistaResultadoRequest request
    ) {
        validarId(candidaturaId,
                "Não foi possível identificar a candidatura selecionada. Atualize a página e tente novamente.");
        validarId(entrevistaId,
                "Não foi possível identificar a entrevista selecionada. Atualize a página e tente novamente.");
        validarEntidade(entidadeId);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Preencha o resultado da entrevista antes de gravar.");
        }
        String parecer = normalizarDominioObrigatorio(
                EmpregoDominio.DOMINIO_PARECER_ENTREVISTA,
                request.parecer(),
                "Selecione o parecer da entrevista."
        );
        String utilizador = utilizadorObrigatorio(request.utilizador());
        CandidaturaDetalheResponse candidatura = buscarPorId(candidaturaId, entidadeId);
        buscarEntrevistaObrigatoria(candidaturaId, entrevistaId);
        if (PARECER_ENTREVISTA_APROVAR.equals(parecer)) {
            validarLimiteAprovacoes(candidatura);
        }

        candidaturaRepository.atualizarResultadoEntrevista(
                candidaturaId,
                entrevistaId,
                parecer,
                texto(request.observacao()),
                ESTADO_ENTREVISTA_REALIZADO,
                utilizador
        );
        return buscarEntrevistaObrigatoria(candidaturaId, entrevistaId);
    }

    private void validarLimiteAprovacoes(CandidaturaDetalheResponse candidatura) {
        Integer ofertaId = candidatura.ofertaId();
        if (ofertaId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Não foi possível identificar a oferta associada à candidatura.");
        }

        CapacidadeOferta capacidade = candidaturaRepository
                .buscarCapacidadeOfertaParaAtualizacao(ofertaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "A oferta associada à candidatura não foi encontrada."));
        Integer numeroVagas = capacidade.numVagas();
        if (numeroVagas == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Não é possível aprovar a entrevista porque o número de vagas da oferta não foi definido.");
        }

        long totalAprovados = candidaturaRepository.contarCandidaturasAprovadas(
                ofertaId,
                candidatura.id()
        );
        if (totalAprovados >= numeroVagas) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Não é possível aprovar a entrevista porque o número de candidatos aprovados "
                            + "não pode ser superior ao número de vagas da oferta (" + numeroVagas + ").");
        }
    }

    private EntrevistaResponse buscarEntrevistaObrigatoria(Integer candidaturaId, Integer entrevistaId) {
        return candidaturaRepository.buscarEntrevista(candidaturaId, entrevistaId)
                .map(this::enriquecerEntrevista)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "A entrevista selecionada não foi encontrada. Atualize a página e tente novamente."));
    }

    private CandidaturaFiltro normalizarFiltro(CandidaturaFiltro filtro) {
        return new CandidaturaFiltro(
                filtro.entidadeId(),
                filtro.candidatoId(),
                texto(filtro.candidato()),
                normalizarDominioOpcional(EmpregoDominio.DOMINIO_STATUS_CANDIDATURA, filtro.estado()),
                normalizarDominioOpcional(EmpregoDominio.DOMINIO_TIPO_OFERTA, filtro.tipoOferta()),
                filtro.ofertaId(),
                texto(filtro.tituloOferta()),
                normalizarDominioOpcional(EmpregoDominio.DOMINIO_CANAL_OFERTA, filtro.canal()),
                filtro.dataInicio(),
                filtro.dataFim(),
                texto(filtro.search())
        );
    }

    private void validarAgendamento(EntrevistaAgendamentoRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Preencha os dados do agendamento antes de gravar.");
        }
        if (request.dataEntrevista() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe a data da entrevista.");
        }
        if (request.horario() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o horário da entrevista.");
        }
        textoObrigatorio(request.localEntrevista(), "Informe o local ou o acesso da entrevista.");
        utilizadorObrigatorio(request.utilizador());
        normalizarDominioObrigatorio(
                EmpregoDominio.DOMINIO_CANAL_ENTREVISTA,
                request.canal(),
                "Selecione a modalidade da entrevista."
        );
    }

    private CandidaturaListaResponse enriquecerLista(
            CandidaturaListaResponse item,
            List<EntrevistaResponse> entrevistas
    ) {
        List<CandidaturaDocumentoResponse> anexos = resolverAnexos(item);
        CandidaturaDocumentoResponse primeiroAnexo = anexos.stream().findFirst().orElse(null);
        String tipoDocumento = temTexto(item.tipoDocumento())
                ? item.tipoDocumento()
                : primeiroAnexo == null ? null : primeiroAnexo.tipo();
        String statusCandidatura = valorDominio(
                EmpregoDominio.DOMINIO_STATUS_CANDIDATURA,
                item.statusCandidatura()
        );
        String statusCandidaturaDesc = empregoDominioService.descricao(
                EmpregoDominio.DOMINIO_STATUS_CANDIDATURA,
                item.statusCandidatura()
        );
        boolean podeAvaliar = podeAvaliar(item.tipoOferta(), item.selecaoIefp());
        CandidaturaAvaliacaoResponse avaliacao = new CandidaturaAvaliacaoResponse(
                statusCandidatura,
                statusCandidaturaDesc,
                item.motivoRecusa(),
                item.selecaoIefp(),
                podeAvaliar
        );

        return new CandidaturaListaResponse(
                item.id(),
                item.pessoaId(),
                item.nomeCandidato(),
                item.dataNascCandidato(),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_SEXO, item.sexoCandidato()),
                item.emailCandidato(),
                item.telefoneCandidato(),
                item.ilhaConcelhoCandidato(),
                item.moradaCandidato(),
                empregoDominioService.descricao(
                        EmpregoDominio.DOMINIO_HABILITACAO_LITERARIA,
                        item.habilitacaoLiterariaCandidato()
                ),
                valorDominio(EmpregoDominio.DOMINIO_TIPO_OFERTA, item.tipoOferta()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_TIPO_OFERTA, item.tipoOferta()),
                item.ofertaId(),
                item.codigoOferta(),
                item.tituloOferta(),
                valorDominio(EmpregoDominio.DOMINIO_CANAL_OFERTA, item.canal()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_CANAL_OFERTA, item.canal()),
                tipoDocumento,
                primeiroAnexo,
                anexos,
                statusCandidatura,
                statusCandidaturaDesc,
                item.motivoRecusa(),
                item.selecaoIefp(),
                podeAvaliar,
                podeAgendarEntrevista(item.statusCandidatura()) && item.entrevistaId() == null,
                item.entrevistaId(),
                Boolean.TRUE.equals(item.podeRegistarResultadoEntrevista()),
                item.dataCandidatura(),
                avaliacao,
                entrevistas
        );
    }

    private List<CandidaturaDocumentoResponse> resolverAnexos(CandidaturaListaResponse item) {
        List<CandidaturaDocumentoResponse> documentos = new ArrayList<>();
        Set<String> identidades = new LinkedHashSet<>();
        adicionarAnexos(item.anexo(), null, documentos, identidades);
        return List.copyOf(documentos);
    }

    private void adicionarAnexos(
            Object valor,
            String tipoPadrao,
            List<CandidaturaDocumentoResponse> documentos,
            Set<String> identidades
    ) {
        if (valor == null) {
            return;
        }
        if (valor instanceof Collection<?> valores) {
            valores.forEach(item -> adicionarAnexos(item, tipoPadrao, documentos, identidades));
            return;
        }
        if (valor instanceof Map<?, ?> mapa) {
            CandidaturaDocumentoResponse documento = converterDocumento(mapa, tipoPadrao);
            if (documento != null) {
                adicionarSemDuplicar(documento, documentos, identidades);
                return;
            }

            Object curriculo = primeiroValor(mapa, "curriculumVitae", "curriculoVitae", "curriculo", "cv");
            Object outros = primeiroValor(mapa, "outrosDocumentos", "documentos", "outros", "anexos");
            adicionarAnexos(curriculo, TIPO_DOCUMENTO_CURRICULO, documentos, identidades);
            adicionarAnexos(outros, TIPO_DOCUMENTO_OUTRO, documentos, identidades);
            if (curriculo == null && outros == null) {
                mapa.values().forEach(item -> adicionarAnexos(item, tipoPadrao, documentos, identidades));
            }
            return;
        }
        if (valor instanceof CandidaturaDocumentoResponse documento) {
            adicionarSemDuplicar(normalizarDocumento(documento), documentos, identidades);
            return;
        }

        String path = texto(valor);
        if (path != null) {
            adicionarSemDuplicar(new CandidaturaDocumentoResponse(
                    tipoPadrao,
                    nomeDoPath(path),
                    path,
                    documentService.gerarLinkPublico(path)
            ), documentos, identidades);
        }
    }

    private CandidaturaDocumentoResponse converterDocumento(Map<?, ?> mapa, String tipoPadrao) {
        String path = texto(primeiroValor(mapa, "path", "caminho", "anexo"));
        String url = texto(primeiroValor(mapa, "url", "previewUrl", "ver_documento"));
        if (!temTexto(path) && !temTexto(url)) {
            return null;
        }

        String tipo = texto(primeiroValor(mapa, "tipo", "tipoDocumento", "idTpDoc", "id_tp_doc"));
        String nome = texto(primeiroValor(mapa, "nome", "name", "fileName", "file_name", "ficheiro"));
        url = documentService.gerarLinkPublico(temTexto(path) ? path : url);
        if (!temTexto(nome)) {
            nome = nomeDoPath(temTexto(path) ? path : url);
        }
        return new CandidaturaDocumentoResponse(
                temTexto(tipo) ? tipo : tipoPadrao,
                nome,
                path,
                url
        );
    }

    private CandidaturaDocumentoResponse normalizarDocumento(CandidaturaDocumentoResponse documento) {
        String url = documentService.gerarLinkPublico(
                temTexto(documento.path()) ? documento.path() : documento.url()
        );
        String nome = temTexto(documento.nome())
                ? documento.nome()
                : nomeDoPath(temTexto(documento.path()) ? documento.path() : url);
        return new CandidaturaDocumentoResponse(documento.tipo(), nome, documento.path(), url);
    }

    private void adicionarSemDuplicar(
            CandidaturaDocumentoResponse documento,
            List<CandidaturaDocumentoResponse> documentos,
            Set<String> identidades
    ) {
        if (documento == null || (!temTexto(documento.path()) && !temTexto(documento.url()))) {
            return;
        }
        String identidade = primeiroTexto(documento.path(), documento.url(), documento.nome());
        if (identidade == null || identidades.add(identidade)) {
            documentos.add(documento);
        }
    }

    private Object primeiroValor(Map<?, ?> mapa, String... chaves) {
        for (String chave : chaves) {
            if (mapa.containsKey(chave)) {
                return mapa.get(chave);
            }
        }
        return null;
    }

    private String primeiroTexto(String... valores) {
        for (String valor : valores) {
            String texto = texto(valor);
            if (texto != null) {
                return texto;
            }
        }
        return null;
    }

    private String nomeDoPath(String valor) {
        String texto = texto(valor);
        if (texto == null) {
            return null;
        }
        int indiceQuery = texto.indexOf('?');
        String semQuery = indiceQuery >= 0 ? texto.substring(0, indiceQuery) : texto;
        int indiceSeparador = Math.max(semQuery.lastIndexOf('/'), semQuery.lastIndexOf('\\'));
        return indiceSeparador >= 0 ? semQuery.substring(indiceSeparador + 1) : semQuery;
    }

    private CandidaturaDetalheResponse enriquecerDetalhe(CandidaturaDetalheResponse item) {
        List<CandidaturaDocumentoResponse> anexos = resolverAnexosDetalhe(item.anexos());
        CandidatoDetalheResponse candidato = enriquecerCandidatoDetalhe(item.candidato());
        return new CandidaturaDetalheResponse(
                item.id(),
                valorDominio(EmpregoDominio.DOMINIO_TIPO_OFERTA, item.tipoOferta()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_TIPO_OFERTA, item.tipoOferta()),
                item.ofertaId(),
                item.codigoOferta(),
                item.tituloOferta(),
                item.entidadeId(),
                item.denominacaoEntidade(),
                item.dataCandidatura(),
                candidato,
                anexos,
                valorDominio(EmpregoDominio.DOMINIO_STATUS_CANDIDATURA, item.statusCandidatura()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_STATUS_CANDIDATURA, item.statusCandidatura()),
                item.motivoRecusa(),
                item.selecaoIefp(),
                podeAvaliar(item.tipoOferta(), item.selecaoIefp()),
                podeAgendarEntrevista(item.statusCandidatura()),
                item.dateCreate(),
                item.userCreate(),
                item.dateUpdate(),
                item.userUpdate()
        );
    }

    private CandidatoDetalheResponse enriquecerCandidatoDetalhe(CandidatoDetalheResponse candidato) {
        if (candidato == null) {
            return null;
        }
        return new CandidatoDetalheResponse(
                candidato.pessoaId(),
                candidato.nome(),
                candidato.dataNascimento(),
                candidato.sexo(),
                candidato.email(),
                candidato.telemovel(),
                candidato.ilhaId(),
                candidato.ilhaDesc(),
                candidato.concelhoId(),
                candidato.concelhoDesc(),
                candidato.localidadeId(),
                candidato.localidadeDesc(),
                candidato.localizacao(),
                candidato.morada(),
                empregoDominioService.descricao(
                        EmpregoDominio.DOMINIO_HABILITACAO_LITERARIA,
                        candidato.habilitacaoAcademica()
                )
        );
    }

    private List<CandidaturaDocumentoResponse> resolverAnexosDetalhe(Object anexosGuardados) {
        List<CandidaturaDocumentoResponse> documentos = new ArrayList<>();
        Set<String> identidades = new LinkedHashSet<>();
        adicionarAnexos(anexosGuardados, null, documentos, identidades);
        return List.copyOf(documentos);
    }

    private EntrevistaResponse enriquecerEntrevista(EntrevistaResponse item) {
        return new EntrevistaResponse(
                item.id(),
                item.candidaturaId(),
                item.pessoaId(),
                item.nomeCandidato(),
                item.dataEntrevista(),
                item.horario(),
                valorDominio(EmpregoDominio.DOMINIO_CANAL_ENTREVISTA, item.canal()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_CANAL_ENTREVISTA, item.canal()),
                item.localEntrevista(),
                valorDominio(EmpregoDominio.DOMINIO_PARECER_ENTREVISTA, item.parecer()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_PARECER_ENTREVISTA, item.parecer()),
                item.observacao(),
                valorDominio(EmpregoDominio.DOMINIO_ESTADO_ENTREVISTA, item.estado()),
                empregoDominioService.descricao(EmpregoDominio.DOMINIO_ESTADO_ENTREVISTA, item.estado()),
                item.dateCreate(),
                item.userCreate(),
                item.dateUpdate(),
                item.userUpdate()
        );
    }

    private boolean podeAgendarEntrevista(String status) {
        String valor = valorDominio(EmpregoDominio.DOMINIO_STATUS_CANDIDATURA, status);
        return STATUS_APROVADO.equals(valor);
    }

    private boolean podeAvaliar(String tipoOferta, Boolean selecaoIefp) {
        String tipo = valorDominio(EmpregoDominio.DOMINIO_TIPO_OFERTA, tipoOferta);
        return TIPO_OFERTA_EMPREGO.equals(tipo)
                || (TIPO_OFERTA_ESTAGIO.equals(tipo) && Boolean.TRUE.equals(selecaoIefp));
    }

    private void validarDisponibilidadeAvaliacao(String tipoOferta, Boolean selecaoIefp) {
        if (podeAvaliar(tipoOferta, selecaoIefp)) {
            return;
        }
        String tipo = valorDominio(EmpregoDominio.DOMINIO_TIPO_OFERTA, tipoOferta);
        if (TIPO_OFERTA_ESTAGIO.equals(tipo)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A candidatura a estágio só pode ser avaliada depois de ser selecionada pelo IEFP."
            );
        }
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "O tipo de oferta da candidatura não permite avaliação."
        );
    }

    private boolean isRecusa(String status) {
        String valor = valorDominio(EmpregoDominio.DOMINIO_STATUS_CANDIDATURA, status);
        return "RECUSADO".equals(valor);
    }

    private void validarId(Integer id, String mensagem) {
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, mensagem);
        }
    }

    private void validarEntidade(Integer entidadeId) {
        if (entidadeId == null || entidadeId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nao foi possivel identificar a entidade selecionada.");
        }
    }

    private String utilizadorObrigatorio(String utilizador) {
        return textoObrigatorio(utilizador,
                "Não foi possível identificar o utilizador. Inicie sessão novamente e repita a operação.");
    }

    private String textoObrigatorio(String valor, String mensagem) {
        String texto = texto(valor);
        if (texto == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, mensagem);
        }
        return texto;
    }

    private String normalizarDominioObrigatorio(String dominio, String valor, String mensagem) {
        String normalizado = normalizarDominioOpcional(dominio, valor);
        if (normalizado == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, mensagem);
        }
        return normalizado;
    }

    private String normalizarDominioOpcional(String dominio, String valor) {
        String texto = texto(valor);
        if (texto == null) {
            return null;
        }
        return empregoDominioService.valorOficial(dominio, texto)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        empregoDominioService.mensagemValorInvalido(dominio, texto)
                ));
    }

    private String valorDominio(String dominio, String valor) {
        return empregoDominioService.valorOficial(dominio, valor).orElse(valor);
    }

    private String texto(String valor) {
        if (valor == null || valor.trim().isEmpty()) {
            return null;
        }
        return valor.trim();
    }

    private String texto(Object valor) {
        return valor == null ? null : texto(valor.toString());
    }

    private boolean temTexto(String valor) {
        return texto(valor) != null;
    }
}
