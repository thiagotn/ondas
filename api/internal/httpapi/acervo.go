package httpapi

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"

	"github.com/thiagotn/ondas/api/internal/acervo"
	"github.com/thiagotn/ondas/api/internal/admin"
	"github.com/thiagotn/ondas/api/internal/auth"
	"github.com/thiagotn/ondas/api/internal/ingest"
)

// trackJSON sai no formato do `Track` do core, de propósito: assim a fase 3
// concatena as duas fontes sem tradutor no meio.
//
// As URLs são SEMPRE as nossas, nunca a assinada do R2 — o catálogo fica 24h no
// navegador e a assinatura vence antes. Quem assina na hora é o 302.
type trackJSON struct {
	ID       string `json:"id"`
	Title    string `json:"title"`
	Artist   string `json:"artist"`
	Genre    string `json:"genre"`
	Dur      int    `json:"dur"`
	Art      string `json:"art"`
	ArtThumb string `json:"artThumb,omitempty"`
	Stream   string `json:"stream"`
	// Forma de onda medida na ingestão. Omitida quando não há: a PWA então
	// desenha barra lisa, que é o certo — ela não conhece esse áudio.
	Peaks string `json:"peaks,omitempty"`
	// Explícito, e não por omissão: `undefined` faria a PWA cair no heurístico
	// `index % 3 === 2` do protótipo e marcar música sua como [pro].
	Premium bool `json:"premium"`
	// Nome de exibição do dono, PRESENTE SÓ QUANDO A FAIXA NÃO É DE QUEM PEDIU.
	//
	// É a ausência dele que separa os dois recortes da biblioteca na PWA
	// (`--acervo` vs `--compartilhadas`, ver `visibleTracks` em
	// packages/core/src/view.ts), então mandá-lo sempre apagaria a distinção.
	//
	// É `users.name` e NUNCA o e-mail: a tela precisa de um rótulo, e o e-mail
	// de uma pessoa não é da outra.
	Owner string `json:"owner,omitempty"`
	// `privada`, `todos` ou `publica`, e só sai na faixa própria — visibilidade é escolha
	// do dono, e para quem recebeu ela não significa nada acionável.
	Visibilidade string `json:"visibilidade,omitempty"`
	// Verdadeiro quando a faixa é aberta a quem não tem login (migração 0016).
	// Sai para QUALQUER um que a receba, ao contrário de `visibilidade`: não é
	// a escolha do dono sendo contada a terceiros, é o fato de que o link dela
	// abre para todo mundo — e a PWA precisa dele para não dizer "só você abre
	// esta faixa" ao copiar o link.
	Publica bool `json:"publica,omitempty"`
}

// O prefixo evita colisão com os ids do Audius nas chaves de curtida, de
// download offline e do cache (`/offline/<id>`).
const prefixoID = "acervo:"

func paraJSON(t acervo.Track) trackJSON { return paraJSONEm(t, "/api/acervo/") }

// paraJSONEm monta a faixa com as URLs sob `base`. São duas bases porque são
// duas portas: `/api/acervo/` exige sessão, `/api/publicas/` não (ver
// publicas.go). O `id` é o MESMO nas duas — é a mesma faixa, e é por ele que
// curtida, link e cache a reconhecem.
func paraJSONEm(t acervo.Track, base string) trackJSON {
	j := trackJSON{
		ID:      prefixoID + t.ID,
		Title:   t.Title,
		Artist:  t.Artist,
		Genre:   t.Genre,
		Dur:     t.DurS,
		Stream:  base + t.ID + "/audio",
		Peaks:   t.Peaks,
		Premium: false,
		Publica: t.Visibilidade == acervo.VisibilidadePublica,
	}
	if t.ArtKey != "" {
		j.Art = base + t.ID + "/art"
	}
	if t.ArtThumbKey != "" {
		j.ArtThumb = base + t.ID + "/art?p=thumb"
	}
	return j
}

// paraJSONVisivel é o `paraJSON` da listagem, onde existe um "eu" para a faixa
// ser comparada: é ele que decide quais dos dois campos novos saem.
func paraJSONVisivel(v acervo.Visivel) trackJSON {
	j := paraJSON(v.Track)
	if v.Minha {
		j.Visibilidade = v.Visibilidade
		return j
	}
	j.Owner = v.DonoNome
	return j
}

type jobJSON struct {
	ID     string `json:"id"`
	Status string `json:"status"`
	URL    string `json:"url"`
	Error  string `json:"error,omitempty"`
	// O mesmo erro, sem idioma. Sai da frase que o worker gravou, pela tabela
	// de `erros.go` — assim job antigo, gravado antes dos códigos, também
	// ganha um. Ver `mensagemDeErro` no worker.
	Code string `json:"code,omitempty"`
	// Preenchido quando o status é `ready`.
	TrackID string `json:"trackId,omitempty"`
	// `pagina` enquanto o link ainda espera o node baixar; `midia` no resto do
	// tempo. A PWA usa para dizer "baixando do site" em vez de "processando".
	Tipo string `json:"tipo,omitempty"`
}

func paraJobJSON(j *acervo.Job) jobJSON {
	saida := jobJSON{
		ID:     j.ID,
		Status: j.Status,
		URL:    j.SourceURL,
		Error:  j.Error,
		Code:   codigoDoJob(j.Error),
		Tipo:   j.Tipo,
	}
	// O link de página continua sendo o que a pessoa vê, mesmo depois que a
	// fonte do job virou `upload:<id>`.
	if j.PaginaURL != "" {
		saida.URL = j.PaginaURL
	}
	if j.TrackID != "" {
		saida.TrackID = prefixoID + j.TrackID
	}
	return saida
}

// idDaRota valida o id antes de ir ao banco: um id que não é uuid faria o pgx
// devolver erro de sintaxe, e o handler responderia 500 onde 404 é o certo.
// O prefixo `acervo:` é tolerado porque é como a PWA enxerga o id.
//
// O trecho é DECODIFICADO antes: `chi.URLParam` devolve o que veio na URL, e um
// cliente que passe o id por `encodeURIComponent` manda `acervo%3A<uuid>`. Sem
// decodificar, o prefixo não casava, o resto não era uuid e a resposta era 404
// para uma faixa que existe — foi assim que a 1.14.0 saiu sem conseguir apagar
// nada. Trecho que não decodifica segue como veio e morre no `uuid.Parse`.
func idDaRota(w http.ResponseWriter, r *http.Request) (string, bool) {
	bruto := chi.URLParam(r, "id")
	if limpo, err := url.PathUnescape(bruto); err == nil {
		bruto = limpo
	}
	id := strings.TrimPrefix(bruto, prefixoID)
	if _, err := uuid.Parse(id); err != nil {
		escreverErro(w, http.StatusNotFound, "faixa não encontrada")
		return "", false
	}
	return id, true
}

// exigirAcervo recusa quando não há credencial de R2 — o login continua de pé
// sem ela, só o acervo não.
func (s *Server) exigirAcervo(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if s.r2 == nil {
			escreverErro(w, http.StatusServiceUnavailable, "acervo não configurado")
			return
		}
		next.ServeHTTP(w, r)
	})
}

// exigirSessaoOuToken aceita os dois chamadores da ingestão: a PWA (cookie) e o
// bot do Telegram (`X-Ondas-Token`), que não tem sessão para usar.
func (s *Server) exigirSessaoOuToken(next http.Handler) http.Handler {
	comSessao := s.exigirSessao(next)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		token := r.Header.Get("X-Ondas-Token")
		if token == "" {
			comSessao.ServeHTTP(w, r)
			return
		}
		user, err := s.usuarioDoToken(r.Context(), token)
		if err != nil {
			slog.Warn("token de ingestão recusado", "ip", clienteIP(r), "erro", err)
			escreverErro(w, http.StatusUnauthorized, "token inválido")
			return
		}
		// `comToken` é o que diz ao handler de ingestão que este pedido é do
		// robô: é dessa marca que depende o teto de `INGEST_DESTINOS`.
		next.ServeHTTP(w, r.WithContext(comToken(comUsuario(r.Context(), user))))
	})
}

// exigirToken só deixa passar o token de máquina. É o inverso de
// `exigirSessao`: aqui o cookie nem é olhado, e uma sessão válida recebe 401.
func (s *Server) exigirToken(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		user, err := s.usuarioDoToken(r.Context(), r.Header.Get("X-Ondas-Token"))
		if err != nil {
			escreverErro(w, http.StatusUnauthorized, "token inválido")
			return
		}
		next.ServeHTTP(w, r.WithContext(comToken(comUsuario(r.Context(), user))))
	})
}

func (s *Server) usuarioDoToken(ctx context.Context, token string) (*auth.User, error) {
	if !s.cfg.IngestPorTokenConfigurado() {
		return nil, errors.New("token de ingestão não configurado")
	}
	if err := confereToken(token, s.cfg.IngestTokenSHA256); err != nil {
		return nil, err
	}
	user, err := s.users.PorEmail(ctx, s.cfg.IngestUserEmail)
	if err != nil {
		return nil, err
	}
	// A mesma régua de `exigirSessao`: conta negada não entra, nem pelo token.
	if user.Status != auth.StatusAprovada {
		return nil, errors.New("a conta dona do token não está aprovada")
	}
	return user, nil
}

func (s *Server) listarAcervo(w http.ResponseWriter, r *http.Request) {
	user := usuarioDe(r.Context())
	faixas, err := s.tracks.Listar(r.Context(), user.ID)
	if err != nil {
		slog.Error("listar acervo", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "não foi possível ler o acervo")
		return
	}
	saida := make([]trackJSON, 0, len(faixas))
	for _, t := range faixas {
		saida = append(saida, paraJSONVisivel(t))
	}
	escreverJSON(w, http.StatusOK, map[string]any{"tracks": saida})
}

// audio redireciona para a URL assinada em vez de servir os bytes.
//
// Os bytes não passam pelo homelab: o link é residencial e o túnel tem teto de
// ~100MB por requisição (ADR 0007). O que passa é um 302 de ~1KB. E como a
// assinatura é feita a cada pedido, ela nunca vence dentro do cache do
// catálogo.
//
// A assinatura dura o TTL configurado OU a faixa inteira mais uma hora, o que
// for maior. O player pede bytes ao longo da escuta (seek, retomada depois de
// pausa), sempre na mesma URL: com o TTL de uma hora, um set de três parava de
// responder no meio. A hora de folga é para quem pausa.
func (s *Server) audio(w http.ResponseWriter, r *http.Request) {
	s.redirecionarAudio(w, r, s.audivelPorSessao)
}

func (s *Server) arte(w http.ResponseWriter, r *http.Request) {
	s.redirecionarArte(w, r, s.audivelPorSessao)
}

// buscaFaixa responde "este pedido pode ouvir esta faixa?" devolvendo a faixa
// ou `acervo.ErrNaoEncontrada`. É o que muda entre as duas famílias de rota —
// a do acervo, que tem sessão, e a de `/publicas`, que não tem — e é a ÚNICA
// coisa que muda: assinar e redirecionar é o mesmo corpo para as duas.
type buscaFaixa func(r *http.Request, id string) (*acervo.Track, error)

// `PorIDAudivel` e não `PorID`: aqui o direito é OUVIR, não mexer. Com `PorID`
// a faixa compartilhada apareceria na lista e morreria num 404 no play — o bug
// que `TestFaixaDeTodosTocaParaAOutraConta` trava.
func (s *Server) audivelPorSessao(r *http.Request, id string) (*acervo.Track, error) {
	return s.tracks.PorIDAudivel(r.Context(), usuarioDe(r.Context()).ID, id)
}

func (s *Server) redirecionarAudio(w http.ResponseWriter, r *http.Request, busca buscaFaixa) {
	s.redirecionarAssinadoPor(w, r, busca,
		func(t *acervo.Track) string { return t.AudioKey },
		func(t *acervo.Track) time.Duration { return time.Duration(t.DurS)*time.Second + time.Hour })
}

func (s *Server) redirecionarArte(w http.ResponseWriter, r *http.Request, busca buscaFaixa) {
	s.redirecionarAssinadoPor(w, r, busca,
		func(t *acervo.Track) string {
			if r.URL.Query().Get("p") == "thumb" && t.ArtThumbKey != "" {
				return t.ArtThumbKey
			}
			return t.ArtKey
		},
		func(*acervo.Track) time.Duration { return 0 })
}

// redirecionarAssinadoPor é o redirect com a validade da assinatura escolhida
// pela faixa. Zero (ou qualquer coisa abaixo do TTL) é o TTL configurado.
func (s *Server) redirecionarAssinadoPor(w http.ResponseWriter, r *http.Request, busca buscaFaixa,
	key func(*acervo.Track) string, validade func(*acervo.Track) time.Duration) {
	id, ok := idDaRota(w, r)
	if !ok {
		return
	}
	t, err := busca(r, id)
	if errors.Is(err, acervo.ErrNaoEncontrada) {
		escreverErro(w, http.StatusNotFound, "faixa não encontrada")
		return
	}
	if err != nil {
		slog.Error("buscar faixa", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "erro ao buscar a faixa")
		return
	}
	k := key(t)
	if k == "" {
		escreverErro(w, http.StatusNotFound, "faixa sem este arquivo")
		return
	}
	url, err := s.r2.URLAssinadaPor(r.Context(), k, validade(t))
	if err != nil {
		slog.Error("assinar url", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "erro ao liberar o arquivo")
		return
	}
	// O redirect não pode ser guardado por ninguém: ele carrega uma assinatura
	// com prazo, e um proxy que o cacheasse entregaria a URL a outra sessão.
	// Vale também para `/publicas`: a faixa pode deixar de ser pública, e um
	// 302 guardado continuaria abrindo a porta.
	w.Header().Set("Cache-Control", "private, no-store")
	http.Redirect(w, r, url, http.StatusFound)
}

func (s *Server) removerFaixa(w http.ResponseWriter, r *http.Request) {
	user := usuarioDe(r.Context())
	id, ok := idDaRota(w, r)
	if !ok {
		return
	}
	err := s.apagarFaixa(r.Context(), user.ID, id)
	if errors.Is(err, acervo.ErrNaoEncontrada) {
		escreverErro(w, http.StatusNotFound, "faixa não encontrada")
		return
	}
	if err != nil {
		slog.Error("remover faixa", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "não foi possível remover")
		return
	}
	escreverJSON(w, http.StatusOK, map[string]string{"status": "removida"})
}

// apagarFaixa remove a faixa do dono e tudo que apontava para ela: curtidas,
// itens de playlist, histórico e os objetos no R2.
//
// É função própria porque dois caminhos apagam faixa — o DELETE de uma, e a
// exclusão da conta, que apaga todas — e a limpeza do que não tem FK não pode
// existir em um só deles.
func (s *Server) apagarFaixa(ctx context.Context, userID, id string) error {
	t, err := s.tracks.Remover(ctx, userID, id)
	if err != nil {
		return err
	}
	// A curtida da faixa sai junto. Sem FK (ver a migração 0006), ninguém faz
	// isso por nós, e a linha ficaria apontando para o nada. O id aqui é o
	// PREFIXADO, porque é assim que ele chega ao navegador e é assim que foi
	// curtido — `idDaRota` acabou de tirar o prefixo para falar com o banco.
	//
	// Melhor-esforço, como a limpeza do R2 logo abaixo: a faixa já foi
	// removida, e uma curtida órfã não é motivo para a resposta acusar erro.
	if err := s.likes.RemoverFaixa(ctx, prefixoID+id); err != nil {
		slog.Error("curtida órfã", "faixa", id, "erro", err)
	}
	// E das playlists, pela mesma razão e com o mesmo id prefixado: a tabela de
	// itens também não tem FK para `tracks` (migração 0008). Sem esta linha a
	// faixa apagada continuaria contando como item, e a playlist mostraria
	// "3 itens" com duas faixas na tela.
	if err := s.playlists.RemoverFaixa(ctx, prefixoID+id); err != nil {
		slog.Error("item de playlist órfão", "faixa", id, "erro", err)
	}
	// E do histórico e do marcador de quem a ouviu — de TODAS as contas, porque
	// faixa compartilhada entra no histórico de quem recebeu. No histórico a
	// linha órfã ainda mostraria título e artista de algo que o dono apagou.
	if err := s.history.RemoverFaixa(ctx, prefixoID+id); err != nil {
		slog.Error("histórico órfão", "faixa", id, "erro", err)
	}
	// A linha já foi apagada; se a limpeza do R2 falhar, o objeto fica órfão
	// mas o acervo do usuário já está correto. Erro vai para o log, não para a
	// resposta.
	for _, k := range []string{t.AudioKey, t.ArtKey, t.ArtThumbKey} {
		if k == "" {
			continue
		}
		// Sem R2 só se chega aqui pela exclusão de conta (as rotas do acervo
		// respondem 503 antes): o objeto fica, e o log diz qual.
		if s.r2 == nil {
			slog.Error("objeto órfão no R2: acervo desligado", "key", k)
			continue
		}
		if err := s.r2.Remover(ctx, k); err != nil {
			slog.Error("objeto órfão no R2", "key", k, "erro", err)
		}
	}
	return nil
}

func (s *Server) ingerir(w http.ResponseWriter, r *http.Request) {
	var req struct {
		URL    string `json:"url"`
		Title  string `json:"title"`
		Artist string `json:"artist"`
		Para   string `json:"para"`
	}
	if !lerJSON(w, r, &req) {
		return
	}
	req.URL = strings.TrimSpace(req.URL)
	if req.URL == "" {
		escreverErro(w, http.StatusBadRequest, "informe a url da mídia")
		return
	}
	if len(req.URL) > 2048 {
		escreverErro(w, http.StatusBadRequest, "url longa demais")
		return
	}
	// A validação de verdade (esquema, destino público) é do worker, que é
	// quem vai conectar. Aqui só barramos o que é obviamente inútil enfileirar.
	if !strings.HasPrefix(req.URL, "http://") && !strings.HasPrefix(req.URL, "https://") {
		escreverErro(w, http.StatusBadRequest, "a url precisa ser http(s)")
		return
	}

	user := usuarioDe(r.Context())
	ctx := r.Context()

	// Pela PWA (sessão), o link é classificado: página do YouTube/SoundCloud é
	// job do node; o resto é mídia, como sempre. Pelo TOKEN nada muda — o bot
	// faz o próprio download e só chega aqui com URL de mídia.
	tipo := ingest.LinkMidia
	if !porTokenDe(ctx) {
		canonica, t, err := ingest.ClassificarLink(req.URL)
		if err != nil {
			escreverErro(w, http.StatusBadRequest, "este link não é de uma faixa")
			return
		}
		req.URL, tipo = canonica, t
		// Página é sempre para a própria conta: publicar para outra pessoa o
		// que se baixou de um site é o caminho do bot, com a conversa dele.
		if tipo == ingest.LinkPagina && strings.TrimSpace(req.Para) != "" {
			escreverErro(w, http.StatusBadRequest, "requisição inválida")
			return
		}
	}

	destino, ok := s.resolverDestino(w, r, req.Para)
	if !ok {
		return
	}
	// COTA: conta que já está no limite nem enfileira. O tamanho ainda não é
	// conhecido — é uma URL —, então aqui a pergunta é "cabe um byte?"; o
	// tamanho de verdade é conferido depois do download (worker) ou no envio
	// do node (`vagaDaPagina`). Vale para o bot também: publicar para uma conta
	// cheia é recusado como qualquer outro caminho.
	dono := user.ID
	if destino.UserID != "" {
		dono = destino.UserID
	}
	if !s.cabeNaCota(w, r, dono, 1) {
		return
	}

	// REPETIDA, pela origem: o link (já canonizado) que esta conta já trouxe
	// nem enfileira. É a recusa barata — nada é baixado. A do CONTEÚDO, pelo
	// hash do arquivo, só o worker pode fazer, e ele repete esta também.
	//
	// Erro de leitura não recusa, como na cota: o worker confere de novo.
	switch existente, errRep := s.tracks.Repetida(ctx, dono, "", req.URL); {
	case errRep == nil:
		escreverErroCod(w, http.StatusConflict, CodFaixaRepetida, acervo.MensagemRepetida,
			map[string]any{"titulo": existente.Title})
		return
	case !errors.Is(errRep, acervo.ErrNaoEncontrada):
		slog.Error("conferir repetida", "erro", errRep)
	}
	// O mesmo link AINDA em andamento devolve o pedido que já existe. O índice
	// de dedupe não cobre isto depois que o node entrega o arquivo (ver
	// `Jobs.PaginaAtiva`).
	if tipo == ingest.LinkPagina {
		if emCurso, errCurso := s.jobs.PaginaAtiva(ctx, user.ID, req.URL); errCurso == nil {
			escreverJSON(w, http.StatusOK, paraJobJSON(emCurso))
			return
		}
	}

	var (
		job  *acervo.Job
		novo bool
		err  error
	)
	if tipo == ingest.LinkPagina {
		job, novo, err = s.jobs.EnfileirarPagina(ctx, user.ID, req.URL)
	} else {
		job, novo, err = s.jobs.Enfileirar(ctx, user.ID, req.URL,
			strings.TrimSpace(req.Title), strings.TrimSpace(req.Artist), destino)
	}
	// O teto de pedidos em andamento é da PWA. Conferido DEPOIS de enfileirar e
	// só para job novo: repetir um pedido que já existe devolve o mesmo job, e
	// isso não pode virar 429.
	if err == nil && novo && !porTokenDe(ctx) {
		if ativos, errAtivos := s.jobs.Ativos(ctx, user.ID); errAtivos == nil && ativos > acervo.MaxAtivosPorConta {
			if errDes := s.jobs.Desistir(ctx, job.ID, "muitos pedidos em andamento — espere um terminar"); errDes != nil {
				slog.Error("desistir do pedido excedente", "erro", errDes)
			}
			escreverErro(w, http.StatusTooManyRequests, "muitos pedidos em andamento — espere um terminar")
			return
		}
	}
	if err != nil {
		slog.Error("enfileirar ingestão", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "não foi possível enfileirar")
		return
	}
	status := http.StatusAccepted
	if !novo {
		// 200 em vez de 202: nada novo foi aceito, o pedido anterior continua.
		status = http.StatusOK
	}
	escreverJSON(w, status, paraJobJSON(job))
}

// cabeNaCota confere a cota e, quando não cabe, já escreve a recusa. Erro de
// leitura NÃO recusa: a cota é um teto de crescimento, e uma falha do banco
// aqui não deve virar "sem espaço" para quem tem espaço — o envio segue, e a
// conferência seguinte pega.
func (s *Server) cabeNaCota(w http.ResponseWriter, r *http.Request, dono string, bytes int64) bool {
	err := s.painel.ConferirCota(r.Context(), dono, bytes)
	var cheio *admin.ErrSemEspaco
	if errors.As(err, &cheio) {
		escreverErroCod(w, http.StatusRequestEntityTooLarge, CodCotaExcedida, admin.MensagemSemEspaco,
			map[string]any{"usado": cheio.UsadoBytes, "cota": cheio.CotaBytes})
		return false
	}
	if err != nil {
		slog.Error("conferir cota", "erro", err)
	}
	return true
}

func (s *Server) statusIngestao(w http.ResponseWriter, r *http.Request) {
	user := usuarioDe(r.Context())
	id, ok := idDaRota(w, r)
	if !ok {
		return
	}
	job, err := s.jobs.PorID(r.Context(), user.ID, id)
	if errors.Is(err, acervo.ErrJobNaoEncontrado) {
		escreverErro(w, http.StatusNotFound, "ingestão não encontrada")
		return
	}
	if err != nil {
		slog.Error("status da ingestão", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "erro ao consultar")
		return
	}
	escreverJSON(w, http.StatusOK, paraJobJSON(job))
}
