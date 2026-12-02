package cv.dge.dge_api_intermed_lab.infrastructure.perfilentidade.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidatoDetalheResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaDetalheResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaFiltro;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.candidatura.CandidaturaListaResponse;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.entrevista.EntrevistaAgendamentoRequest;
import cv.dge.dge_api_intermed_lab.application.perfilentidade.dto.entrevista.EntrevistaResponse;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class GestaoCandidaturaRepository {

    private static final String CAMPOS_CANDIDATURA_DETALHE = """
            c.id,
            c.pessoa_id,
            c.nome,
            c.tipo_oferta,
            c.id_oferta,
            c.entidade_id,
            c.selecao_iefp,
            c.canal,
            c.status_candidatura,
            c.anexos,
            c.motivo_recusa,
            c.habilitacao_academica,
            c.date_create,
            c.user_create,
            c.date_update,
            c.user_update,
            o.codigo_referencia,
            o.titulo,
            o.denominacao_entidade
            """;

    private final JdbcTemplate empregoJdbcTemplate;
    private final JdbcTemplate globalJdbcTemplate;
    private final ObjectMapper objectMapper;

    public GestaoCandidaturaRepository(
            @Qualifier("primaryDataSource") DataSource primaryDataSource,
            @Qualifier("tertiaryDataSource") DataSource tertiaryDataSource,
            ObjectMapper objectMapper
    ) {
        this.empregoJdbcTemplate = new JdbcTemplate(primaryDataSource);
        this.globalJdbcTemplate = new JdbcTemplate(tertiaryDataSource);
        this.objectMapper = objectMapper;
    }

    public List<CandidaturaListaResponse> listar(CandidaturaFiltro filtro) {
        List<Object> params = new ArrayList<>();
        String where = construirWhere(filtro, params);
        String sql = """
                SELECT
                    c.id,
                    c.pessoa_id,
                    c.nome,
                    c.tipo_oferta,
                    c.id_oferta,
                    c.canal,
                    c.status_candidatura,
                    c.selecao_iefp,
                    c.habilitacao_academica,
                    c.anexos,
                    c.motivo_recusa,
                    c.date_create,
                    o.codigo_referencia,
                    o.titulo,
                    entrevista.id AS entrevista_id
                FROM emprego_t_candidatura_oferta c
                LEFT JOIN emprego_t_oferta o ON o.id = c.id_oferta
                LEFT JOIN LATERAL (
                    SELECT e.id
                    FROM emprego_t_entrevista_oferta e
                    WHERE e.id_candidatura = c.id
                      AND UPPER(TRIM(COALESCE(e.estado, 'PENDENTE'))) = 'PENDENTE'
                    ORDER BY e.date_create DESC NULLS LAST, e.id DESC
                    FETCH FIRST 1 ROWS ONLY
                ) entrevista ON TRUE
                """ + where + """
                ORDER BY c.date_create DESC NULLS LAST, c.id DESC
                """;

        return empregoJdbcTemplate.query(sql, (rs, rowNum) -> {
            Long pessoaId = getLong(rs, "pessoa_id");
            CandidatoDetalheResponse candidato = buscarCandidato(
                    pessoaId,
                    rs.getString("nome"),
                    rs.getString("habilitacao_academica")
            );
            Object anexo = readJson(rs.getObject("anexos"));
            Integer entrevistaId = rs.getObject("entrevista_id", Integer.class);

            return new CandidaturaListaResponse(
                    rs.getInt("id"),
                    pessoaId,
                    candidato.nome(),
                    candidato.dataNascimento(),
                    candidato.sexo(),
                    candidato.email(),
                    candidato.telemovel(),
                    candidato.localizacao(),
                    candidato.morada(),
                    candidato.habilitacaoAcademica(),
                    rs.getString("tipo_oferta"),
                    rs.getString("tipo_oferta"),
                    rs.getObject("id_oferta", Integer.class),
                    rs.getString("codigo_referencia"),
                    rs.getString("titulo"),
                    rs.getString("canal"),
                    rs.getString("canal"),
                    extrairTipoDocumento(anexo),
                    anexo,
                    null,
                    rs.getString("status_candidatura"),
                    rs.getString("status_candidatura"),
                    rs.getString("motivo_recusa"),
                    rs.getObject("selecao_iefp", Boolean.class),
                    null,
                    null,
                    entrevistaId,
                    entrevistaId != null,
                    rs.getObject("date_create", LocalDateTime.class),
                    null,
                    List.of()
            );
        }, params.toArray());
    }

    public Optional<CandidaturaDetalheResponse> buscarPorId(Integer id, Integer entidadeId) {
        String sql = """
                SELECT
                """ + CAMPOS_CANDIDATURA_DETALHE + """
                FROM emprego_t_candidatura_oferta c
                LEFT JOIN emprego_t_oferta o ON o.id = c.id_oferta
                WHERE c.id = ?
                  AND c.entidade_id = ?
                """;

        List<CandidaturaDetalheResponse> resultados = empregoJdbcTemplate.query(sql, (rs, rowNum) -> {
            Long pessoaId = getLong(rs, "pessoa_id");
            String nomeFallback = rs.getString("nome");
            String habilitacaoAcademica = rs.getString("habilitacao_academica");
            return new CandidaturaDetalheResponse(
                    rs.getInt("id"),
                    rs.getString("tipo_oferta"),
                    rs.getString("tipo_oferta"),
                    rs.getObject("id_oferta", Integer.class),
                    rs.getString("codigo_referencia"),
                    rs.getString("titulo"),
                    rs.getObject("entidade_id", Integer.class),
                    rs.getString("denominacao_entidade"),
                    rs.getObject("date_create", LocalDateTime.class),
                    buscarCandidato(pessoaId, nomeFallback, habilitacaoAcademica),
                    readJson(rs.getObject("anexos")),
                    rs.getString("status_candidatura"),
                    rs.getString("status_candidatura"),
                    rs.getString("motivo_recusa"),
                    rs.getObject("selecao_iefp", Boolean.class),
                    null,
                    null,
                    rs.getObject("date_create", LocalDateTime.class),
                    rs.getString("user_create"),
                    rs.getObject("date_update", LocalDateTime.class),
                    rs.getString("user_update")
            );
        }, id, entidadeId);

        return resultados.stream().findFirst();
    }

    public void atualizarAvaliacao(
            Integer id,
            Integer entidadeId,
            String status,
            String motivoRecusa,
            String utilizador
    ) {
        empregoJdbcTemplate.update(
                """
                        UPDATE emprego_t_candidatura_oferta
                        SET status_candidatura = ?,
                            motivo_recusa = ?,
                            date_update = ?,
                            user_update = ?
                        WHERE id = ?
                          AND entidade_id = ?
                        """,
                status,
                motivoRecusa,
                Timestamp.valueOf(LocalDateTime.now()),
                utilizador,
                id,
                entidadeId
        );
    }

    public Integer inserirEntrevista(
            Integer candidaturaId,
            CandidaturaDetalheResponse candidatura,
            EntrevistaAgendamentoRequest request,
            String estado
    ) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        LocalDateTime agora = LocalDateTime.now();
        CandidatoDetalheResponse candidato = candidatura.candidato();

        empregoJdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                            INSERT INTO emprego_t_entrevista_oferta (
                                nome,
                                pessoa_id,
                                id_candidatura,
                                data_entrevista,
                                horario,
                                canal,
                                local_entrevista,
                                estado,
                                date_create,
                                user_create
                            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                    new String[]{"id"}
            );
            ps.setString(1, candidato == null ? null : candidato.nome());
            setLong(ps, 2, candidato == null ? null : candidato.pessoaId());
            ps.setInt(3, candidaturaId);
            ps.setObject(4, request.dataEntrevista());
            ps.setObject(5, request.horario());
            ps.setString(6, request.canal());
            ps.setString(7, request.localEntrevista());
            ps.setString(8, estado);
            ps.setTimestamp(9, Timestamp.valueOf(agora));
            ps.setString(10, request.utilizador());
            return ps;
        }, keyHolder);

        Number id = keyHolder.getKey();
        return id == null ? null : id.intValue();
    }

    public List<EntrevistaResponse> listarEntrevistas(Integer candidaturaId) {
        return listarEntrevistas(candidaturaId, null);
    }

    public List<EntrevistaResponse> listarEntrevistas(Integer candidaturaId, String search) {
        List<Object> params = new ArrayList<>();
        params.add(candidaturaId);
        StringBuilder sql = new StringBuilder(
                """
                        SELECT
                            id,
                            id_candidatura,
                            pessoa_id,
                            nome,
                            data_entrevista,
                            horario,
                            canal,
                            local_entrevista,
                            parecer_entrevista,
                            resultado_entrevista,
                            estado,
                            date_create,
                            user_create,
                            date_update,
                            user_update
                        FROM emprego_t_entrevista_oferta
                        WHERE id_candidatura = ?
                        """);
        if (temTexto(search)) {
            sql.append("""
                     AND CONCAT_WS(' ',
                         nome, data_entrevista::text, horario::text, canal,
                         local_entrevista, parecer_entrevista, resultado_entrevista,
                         estado, date_create::text, user_create
                     ) ILIKE ?
                    """);
            params.add("%" + search.trim() + "%");
        }
        sql.append(" ORDER BY date_create DESC NULLS LAST, id DESC");
        return empregoJdbcTemplate.query(
                sql.toString(),
                this::mapEntrevista,
                params.toArray()
        );
    }

    public List<EntrevistaResponse> listarEntrevistasPorCandidaturas(List<Integer> candidaturaIds) {
        if (candidaturaIds == null || candidaturaIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(candidaturaIds.size(), "?"));
        String sql = """
                SELECT
                    id,
                    id_candidatura,
                    pessoa_id,
                    nome,
                    data_entrevista,
                    horario,
                    canal,
                    local_entrevista,
                    parecer_entrevista,
                    resultado_entrevista,
                    estado,
                    date_create,
                    user_create,
                    date_update,
                    user_update
                FROM emprego_t_entrevista_oferta
                WHERE id_candidatura IN (%s)
                ORDER BY id_candidatura, date_create DESC NULLS LAST, id DESC
                """.formatted(placeholders);
        return empregoJdbcTemplate.query(sql, this::mapEntrevista, candidaturaIds.toArray());
    }

    public Optional<EntrevistaResponse> buscarEntrevista(Integer candidaturaId, Integer entrevistaId) {
        List<EntrevistaResponse> resultados = empregoJdbcTemplate.query(
                """
                        SELECT
                            id,
                            id_candidatura,
                            pessoa_id,
                            nome,
                            data_entrevista,
                            horario,
                            canal,
                            local_entrevista,
                            parecer_entrevista,
                            resultado_entrevista,
                            estado,
                            date_create,
                            user_create,
                            date_update,
                            user_update
                        FROM emprego_t_entrevista_oferta
                        WHERE id_candidatura = ?
                          AND id = ?
                        """,
                this::mapEntrevista,
                candidaturaId,
                entrevistaId
        );
        return resultados.stream().findFirst();
    }

    public Optional<CapacidadeOferta> buscarCapacidadeOfertaParaAtualizacao(Integer ofertaId) {
        List<CapacidadeOferta> resultados = empregoJdbcTemplate.query(
                """
                        SELECT num_vagas
                        FROM emprego_t_oferta
                        WHERE id = ?
                        FOR UPDATE
                        """,
                (rs, rowNum) -> new CapacidadeOferta(rs.getObject("num_vagas", Integer.class)),
                ofertaId
        );
        return resultados.stream().findFirst();
    }

    public long contarCandidaturasAprovadas(Integer ofertaId, Integer candidaturaIdExcluir) {
        Long total = empregoJdbcTemplate.queryForObject(
                """
                        SELECT COUNT(DISTINCT candidatura.id)
                        FROM emprego_t_candidatura_oferta candidatura
                        INNER JOIN emprego_t_entrevista_oferta entrevista
                                ON entrevista.id_candidatura = candidatura.id
                        WHERE candidatura.id_oferta = ?
                          AND candidatura.id <> ?
                          AND UPPER(TRIM(COALESCE(entrevista.parecer_entrevista, ''))) IN
                              ('APROVAR', 'APROVADO', 'APROVADA', 'FAVORAVEL')
                        """,
                Long.class,
                ofertaId,
                candidaturaIdExcluir
        );
        return total == null ? 0L : total;
    }

    public void atualizarResultadoEntrevista(
            Integer candidaturaId,
            Integer entrevistaId,
            String parecer,
            String observacao,
            String estado,
            String utilizador
    ) {
        empregoJdbcTemplate.update(
                """
                        UPDATE emprego_t_entrevista_oferta
                        SET parecer_entrevista = ?,
                            resultado_entrevista = ?,
                            estado = ?,
                            date_update = ?,
                            user_update = ?
                        WHERE id_candidatura = ?
                          AND id = ?
                        """,
                parecer,
                observacao,
                estado,
                Timestamp.valueOf(LocalDateTime.now()),
                utilizador,
                candidaturaId,
                entrevistaId
        );
    }

    private CandidatoDetalheResponse buscarCandidato(Long pessoaId, String nomeFallback, String habilitacaoAcademica) {
        if (pessoaId == null) {
            return new CandidatoDetalheResponse(
                    null, nomeFallback, null, null, null, null, null, null,
                    null, null, null, null, null, null, habilitacaoAcademica
            );
        }

        List<CandidatoDetalheResponse> resultados = globalJdbcTemplate.query(
                """
                        SELECT
                            id,
                            nome,
                            data_nasc,
                            sexo,
                            email,
                            telefone,
                            ilha_id,
                            concelho_id,
                            localidade_id
                        FROM ci_t_pessoa
                        WHERE id = ?
                        """,
                (rs, rowNum) -> {
                    String ilhaId = texto(rs.getObject("ilha_id"));
                    String concelhoId = texto(rs.getObject("concelho_id"));
                    String localidadeId = texto(rs.getObject("localidade_id"));
                    String ilhaDesc = buscarNomeGeografia(ilhaId).orElse(ilhaId);
                    String concelhoDesc = buscarNomeGeografia(concelhoId).orElse(concelhoId);
                    String localidadeDesc = buscarNomeGeografia(localidadeId).orElse(localidadeId);
                    String nome = textoOuPadrao(rs.getString("nome"), nomeFallback);

                    return new CandidatoDetalheResponse(
                            getLong(rs, "id"),
                            nome,
                            getLocalDate(rs, "data_nasc"),
                            rs.getString("sexo"),
                            rs.getString("email"),
                            rs.getString("telefone"),
                            ilhaId,
                            ilhaDesc,
                            concelhoId,
                            concelhoDesc,
                            localidadeId,
                            localidadeDesc,
                            juntarLocalizacao(ilhaDesc, concelhoDesc),
                            localidadeDesc,
                            habilitacaoAcademica
                    );
                },
                pessoaId
        );

        return resultados.stream().findFirst().orElseGet(() -> new CandidatoDetalheResponse(
                pessoaId, nomeFallback, null, null, null, null, null, null,
                null, null, null, null, null, null, habilitacaoAcademica
        ));
    }

    private Optional<String> buscarNomeGeografia(String idOuCodigo) {
        if (!temTexto(idOuCodigo)) {
            return Optional.empty();
        }
        List<String> resultados = globalJdbcTemplate.query(
                """
                        SELECT nome
                        FROM global_geografia
                        WHERE id = ?
                           OR UPPER(codigo) = UPPER(?)
                        FETCH FIRST 1 ROWS ONLY
                        """,
                (rs, rowNum) -> rs.getString("nome"),
                idOuCodigo.trim(),
                idOuCodigo.trim()
        );
        return resultados.stream()
                .filter(this::temTexto)
                .findFirst();
    }

    private EntrevistaResponse mapEntrevista(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new EntrevistaResponse(
                rs.getInt("id"),
                rs.getObject("id_candidatura", Integer.class),
                getLong(rs, "pessoa_id"),
                rs.getString("nome"),
                rs.getObject("data_entrevista", LocalDate.class),
                rs.getObject("horario", LocalTime.class),
                rs.getString("canal"),
                rs.getString("canal"),
                rs.getString("local_entrevista"),
                rs.getString("parecer_entrevista"),
                rs.getString("parecer_entrevista"),
                rs.getString("resultado_entrevista"),
                rs.getString("estado"),
                rs.getString("estado"),
                rs.getObject("date_create", LocalDateTime.class),
                rs.getString("user_create"),
                rs.getObject("date_update", LocalDateTime.class),
                rs.getString("user_update")
        );
    }

    private String construirWhere(CandidaturaFiltro filtro, List<Object> params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");

        if (filtro.entidadeId() != null) {
            where.append(" AND c.entidade_id = ?");
            params.add(filtro.entidadeId());
        }
        if (filtro.candidatoId() != null) {
            where.append(" AND c.pessoa_id = ?");
            params.add(filtro.candidatoId());
        }
        if (temTexto(filtro.candidato())) {
            where.append(" AND c.nome ILIKE ?");
            params.add("%" + filtro.candidato().trim() + "%");
        }
        adicionarFiltroTexto(where, params, "c.status_candidatura", filtro.estado());
        adicionarFiltroTexto(where, params, "c.tipo_oferta", filtro.tipoOferta());
        if (filtro.ofertaId() != null) {
            where.append(" AND c.id_oferta = ?");
            params.add(filtro.ofertaId());
        }
        if (temTexto(filtro.tituloOferta())) {
            where.append(" AND o.titulo ILIKE ?");
            params.add("%" + filtro.tituloOferta().trim() + "%");
        }
        adicionarFiltroTexto(where, params, "c.canal", filtro.canal());
        if (filtro.dataInicio() != null) {
            where.append(" AND c.date_create::date >= ?");
            params.add(filtro.dataInicio());
        }
        if (filtro.dataFim() != null) {
            where.append(" AND c.date_create::date <= ?");
            params.add(filtro.dataFim());
        }
        if (temTexto(filtro.search())) {
            where.append("""
                     AND CONCAT_WS(' ',
                         c.nome, c.tipo_oferta, o.codigo_referencia, o.titulo,
                         c.canal, c.status_candidatura, c.selecao_iefp::text,
                         c.habilitacao_academica, c.motivo_recusa,
                         c.date_create::text, c.user_create
                     ) ILIKE ?
                    """);
            params.add("%" + filtro.search().trim() + "%");
        }

        return where + " ";
    }

    private void adicionarFiltroTexto(StringBuilder where, List<Object> params, String coluna, String valor) {
        if (!temTexto(valor)) {
            return;
        }
        where.append(" AND UPPER(").append(coluna).append(") = UPPER(?)");
        params.add(valor.trim());
    }

    private Object readJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            Object resultado = objectMapper.readValue(value.toString(), new TypeReference<>() {
            });
            for (int nivel = 0; nivel < 2 && resultado instanceof String texto && pareceJson(texto); nivel++) {
                resultado = objectMapper.readValue(texto, new TypeReference<>() {
                });
            }
            return resultado;
        } catch (Exception ex) {
            return value.toString();
        }
    }

    public record CapacidadeOferta(Integer numVagas) {
    }

    private boolean pareceJson(String valor) {
        if (!temTexto(valor)) {
            return false;
        }
        String texto = valor.trim();
        return (texto.startsWith("{") && texto.endsWith("}"))
                || (texto.startsWith("[") && texto.endsWith("]"))
                || (texto.startsWith("\"") && texto.endsWith("\""));
    }

    private String extrairTipoDocumento(Object anexos) {
        if (anexos instanceof java.util.Map<?, ?> mapa) {
            Object curriculo = primeiroValor(mapa, "curriculumVitae", "curriculoVitae", "curriculo", "cv");
            String tipoCurriculo = extrairTipoDocumentoDoValor(curriculo);
            if (temTexto(tipoCurriculo)) {
                return tipoCurriculo;
            }
            if (curriculo != null) {
                return "CURRICULO_VITAE";
            }
            Object outros = primeiroValor(mapa, "outrosDocumentos", "documentos", "anexos");
            return extrairTipoDocumentoDoValor(outros);
        }
        return extrairTipoDocumentoDoValor(anexos);
    }

    private String extrairTipoDocumentoDoValor(Object valor) {
        if (valor instanceof java.util.Map<?, ?> mapa) {
            Object tipo = primeiroValor(mapa, "tipo", "tipoDocumento", "idTpDoc", "id_tp_doc");
            return texto(tipo);
        }
        if (valor instanceof Iterable<?> valores) {
            for (Object item : valores) {
                String tipo = extrairTipoDocumentoDoValor(item);
                if (temTexto(tipo)) {
                    return tipo;
                }
            }
        }
        return null;
    }

    private Object primeiroValor(java.util.Map<?, ?> mapa, String... chaves) {
        for (String chave : chaves) {
            if (mapa.containsKey(chave)) {
                return mapa.get(chave);
            }
        }
        return null;
    }

    private void setLong(PreparedStatement ps, int index, Long value) throws java.sql.SQLException {
        if (value == null) {
            ps.setNull(index, Types.BIGINT);
            return;
        }
        ps.setLong(index, value);
    }

    private Long getLong(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        Object value = rs.getObject(column);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(value.toString());
    }

    private LocalDate getLocalDate(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        Object value = rs.getObject(column);
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    private String texto(Object valor) {
        if (valor == null) {
            return null;
        }
        String texto = valor.toString().trim();
        return texto.isEmpty() ? null : texto;
    }

    private String textoOuPadrao(String valor, String padrao) {
        return temTexto(valor) ? valor : padrao;
    }

    private String juntarLocalizacao(String ilha, String concelho) {
        if (!temTexto(ilha)) {
            return concelho;
        }
        if (!temTexto(concelho)) {
            return ilha;
        }
        return ilha + " / " + concelho;
    }

    private boolean temTexto(String valor) {
        return valor != null && !valor.trim().isEmpty();
    }
}
