package httpapi

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/stretchr/testify/require"

	"github.com/thiagotn/ondas/api/internal/acervo"
	"github.com/thiagotn/ondas/api/internal/dbtest"
)

const faixaC = "33333333-3333-4333-8333-333333333333"

// publicar põe a faixa em `publica` pelo único caminho que existe para isso.
func publicar(t *testing.T, tracks *acervo.Tracks, id string) {
	t.Helper()
	_, _, err := tracks.DefinirVisibilidadePeloAdmin(context.Background(), id, acervo.VisibilidadePublica)
	require.NoError(t, err)
}

// O teste central: sem cookie nenhum, a lista traz SÓ as públicas, e elas
// tocam. As outras duas visibilidades não aparecem nem pelo id.
func TestVisitanteSoVeESoTocaOQueEPublico(t *testing.T) {
	r, pool, _ := montar(t, true)
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "aberta", acervo.VisibilidadePrivada)
	semearFaixaDe(t, pool, tracks, dono, faixaB, "das contas", acervo.VisibilidadeTodos)
	semearFaixaDe(t, pool, tracks, dono, faixaC, "fechada", acervo.VisibilidadePrivada)
	publicar(t, tracks, faixaA)

	faixas := listar(t, r, nil, httptest.NewRequest(http.MethodGet, "/api/publicas", nil))
	require.Equal(t, []string{"aberta"}, titulos(faixas))

	f := faixas[0]
	// O id é o de sempre; só as URLs mudam de porta.
	require.Equal(t, "acervo:"+faixaA, f["id"])
	require.Equal(t, "/api/publicas/"+faixaA+"/audio", f["stream"])
	require.Equal(t, false, f["premium"])
	require.Equal(t, true, f["publica"])
	// O dono vai sempre (é o que faz a PWA tratá-la como faixa de outra
	// pessoa), e é o nome — nunca o e-mail.
	require.NotEmpty(t, f["owner"])
	require.NotContains(t, f["owner"], "@")
	// Visibilidade é assunto do dono; para o visitante ela não sai.
	require.NotContains(t, f, "visibilidade")

	w := servir(r, httptest.NewRequest(http.MethodGet, "/api/publicas/"+faixaA+"/audio", nil))
	require.Equal(t, http.StatusFound, w.Code)
	require.Contains(t, w.Header().Get("Location"), "X-Amz-Signature=")
	require.Equal(t, "private, no-store", w.Header().Get("Cache-Control"))

	// `todos`, `privada` e um uuid que não existe: a MESMA resposta. É isto
	// que impede a rota sem login de virar oráculo de "este uuid é de alguém".
	inexistente := "99999999-9999-4999-8999-999999999999"
	var corpos []string
	for _, id := range []string{faixaB, faixaC, inexistente} {
		w := servir(r, httptest.NewRequest(http.MethodGet, "/api/publicas/"+id+"/audio", nil))
		require.Equal(t, http.StatusNotFound, w.Code, id)
		corpos = append(corpos, w.Body.String())
	}
	require.Equal(t, corpos[0], corpos[1])
	require.Equal(t, corpos[0], corpos[2])
}

// A porta nova não afrouxa a antiga: a MESMA faixa pública continua pedindo
// sessão em `/api/acervo`.
func TestFaixaPublicaNaoAbreORestoDoAcervoSemSessao(t *testing.T) {
	r, pool, _ := montar(t, true)
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "aberta", acervo.VisibilidadePrivada)
	publicar(t, tracks, faixaA)

	for _, caminho := range []string{"/api/acervo", "/api/acervo/" + faixaA + "/audio"} {
		w := servir(r, httptest.NewRequest(http.MethodGet, caminho, nil))
		require.Equal(t, http.StatusUnauthorized, w.Code, caminho)
	}
	w := servir(r, httptest.NewRequest(http.MethodDelete, "/api/publicas/"+faixaA, nil))
	require.NotEqual(t, http.StatusOK, w.Code, "visitante só ouve")
}

// `publica` contém `todos`: quem tem conta vê e toca pela rota de sempre.
func TestFaixaPublicaApareceETocaParaOutraConta(t *testing.T) {
	r, pool, cfg := montar(t, true)
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	outra := dbtest.CriarUsuario(t, pool, "outra@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "aberta", acervo.VisibilidadePrivada)
	publicar(t, tracks, faixaA)

	faixas := listar(t, r, cfg, comCookie(t, cfg, httptest.NewRequest(http.MethodGet, "/api/acervo", nil), outra))
	require.Equal(t, []string{"aberta"}, titulos(faixas))
	require.NotEmpty(t, faixas[0]["owner"])
	require.Equal(t, true, faixas[0]["publica"])

	w := servir(r, comCookie(t, cfg,
		httptest.NewRequest(http.MethodGet, "/api/acervo/"+faixaA+"/audio", nil), outra))
	require.Equal(t, http.StatusFound, w.Code)

	// E o dono vê o degrau em que a faixa está.
	minhas := listar(t, r, cfg, comCookie(t, cfg, httptest.NewRequest(http.MethodGet, "/api/acervo", nil), dono))
	require.Equal(t, acervo.VisibilidadePublica, minhas[0]["visibilidade"])
}

// O dono NÃO publica: abrir áudio a quem não tem login é do painel. Mas ele
// pode recolher o que o admin abriu — a faixa é dele.
func TestDonoNaoPublicaMasPodeRecolher(t *testing.T) {
	r, pool, cfg := montar(t, true)
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "minha", acervo.VisibilidadePrivada)

	w := servir(r, comCookie(t, cfg, patchCompartilhamento(t, faixaA, `{"visibilidade":"publica"}`), dono))
	require.Equal(t, http.StatusBadRequest, w.Code, w.Body.String())
	require.Empty(t, listar(t, r, nil, httptest.NewRequest(http.MethodGet, "/api/publicas", nil)))

	publicar(t, tracks, faixaA)
	w = servir(r, comCookie(t, cfg, patchCompartilhamento(t, faixaA, `{"visibilidade":"privada"}`), dono))
	require.Equal(t, http.StatusOK, w.Code, w.Body.String())
	require.Empty(t, listar(t, r, nil, httptest.NewRequest(http.MethodGet, "/api/publicas", nil)))
}

func TestAdminDefineAVisibilidadeDaFaixa(t *testing.T) {
	r, pool, cfg := montarComAdmin(t)
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "Minha Faixa", acervo.VisibilidadePrivada)
	patch := func(id, corpo string) *http.Request {
		return pedidoJSON(t, http.MethodPatch, "/api/admin/faixas/"+id, corpo)
	}

	// Sem o token de admin a rota não abre — nem com a sessão do próprio dono.
	w := servir(r, patch(faixaA, `{"visibilidade":"publica"}`))
	require.Equal(t, http.StatusUnauthorized, w.Code)
	w = servir(r, comCookie(t, cfg, patch(faixaA, `{"visibilidade":"publica"}`), dono))
	require.Equal(t, http.StatusUnauthorized, w.Code)

	for _, vis := range []string{"publica", "todos", "privada", "publica"} {
		w := servir(r, comAdmin(patch(faixaA, `{"visibilidade":"`+vis+`"}`)))
		require.Equal(t, http.StatusOK, w.Code, w.Body.String())
		require.Equal(t, vis, corpoDe(t, w)["visibilidade"])
	}
	require.Len(t, listar(t, r, nil, httptest.NewRequest(http.MethodGet, "/api/publicas", nil)), 1)

	w = servir(r, comAdmin(patch(faixaA, `{"visibilidade":"mundo"}`)))
	require.Equal(t, http.StatusBadRequest, w.Code)
	w = servir(r, comAdmin(patch("99999999-9999-4999-8999-999999999999", `{"visibilidade":"publica"}`)))
	require.Equal(t, http.StatusNotFound, w.Code)

	// O histórico do painel guarda de onde e para onde a faixa foi.
	w = servir(r, comAdmin(httptest.NewRequest(http.MethodGet, "/api/admin/eventos", nil)))
	require.Equal(t, http.StatusOK, w.Code)
	require.Contains(t, w.Body.String(), "faixa.visibilidade")
	require.Contains(t, w.Body.String(), "privada → publica")
}

// A prévia de link de faixa do acervo só fala quando a faixa é pública; a
// privada e a inexistente continuam recebendo o mesmo cartão mudo.
func TestOGDeFaixaDoAcervoSoFalaSeForPublica(t *testing.T) {
	r, pool, cfg := montar(t, true)
	cfg.OrigemPWA = "https://music.exemplo.test"
	tracks := acervo.NewTracks(pool)
	dono := dbtest.CriarUsuario(t, pool, "dono@exemplo.test")
	semearFaixaDe(t, pool, tracks, dono, faixaA, "Aberta ao Mundo", acervo.VisibilidadePrivada)
	semearFaixaDe(t, pool, tracks, dono, faixaB, "Segredo", acervo.VisibilidadeTodos)
	publicar(t, tracks, faixaA)
	seg := func(id string) string { return "_" + strings.ReplaceAll(id, "-", "") }

	aberta := pedirOG(t, r, seg(faixaA))
	require.Contains(t, aberta.Body.String(), `property="og:title" content="Aberta ao Mundo"`)

	fechada := pedirOG(t, r, seg(faixaB))
	sumida := pedirOG(t, r, seg("99999999-9999-4999-8999-999999999999"))
	require.NotContains(t, fechada.Body.String(), "Segredo")
	require.Contains(t, fechada.Body.String(), "faixa privada")
	require.Equal(t,
		strings.ReplaceAll(fechada.Body.String(), seg(faixaB), "<seg>"),
		strings.ReplaceAll(sumida.Body.String(), seg("99999999-9999-4999-8999-999999999999"), "<seg>"),
	)
}
