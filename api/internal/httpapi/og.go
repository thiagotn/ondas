package httpapi

import (
	"errors"
	"fmt"
	"html/template"
	"log/slog"
	"net/http"
	"regexp"
	"strings"

	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"

	"github.com/thiagotn/ondas/api/internal/acervo"
	"github.com/thiagotn/ondas/api/internal/audius"
)

// Prévia de link (Open Graph).
//
// A PWA é estática, então o robô do WhatsApp que busca a prévia recebe um
// HTML sem nada específico da faixa. O nginx manda **só os robôs** para cá
// (ver o `map` de User-Agent em `packages/web/nginx.conf`); gente continua
// recebendo o `index.html` e a SPA.

// Leitura do token do link. É uma PORTA do que está em
// `packages/core/src/share.ts`, não um import: a imagem desta API é
// construída com o contexto `api/` apenas, então nada aqui pode depender de
// arquivo do monorepo — nem o teste. A tabela de casos do teste TS está
// repetida em `og_test.go` de propósito.
var (
	tokenPublico = regexp.MustCompile(`^[A-Za-z0-9]{3,32}$`)
	tokenPrivado = regexp.MustCompile(`^[0-9a-fA-F]{32}$`)
)

const maxSegmento = 120

// idDoToken lê o segmento de `/t/<seg>`.
//
// `privado` é faixa do acervo: dela não se diz nada, nem que existe — a não ser
// que o admin a tenha publicado (ver `ogDoAcervo`).
func idDoToken(seg string) (publico string, privado bool, ok bool) {
	if seg == "" || len(seg) > maxSegmento {
		return "", false, false
	}
	if resto, achou := strings.CutPrefix(seg, "_"); achou {
		return "", true, tokenPrivado.MatchString(resto)
	}
	token := seg
	if i := strings.LastIndex(seg, "-"); i >= 0 {
		token = seg[i+1:]
	}
	if !tokenPublico.MatchString(token) {
		return "", false, false
	}
	return token, false, true
}

type dadosOG struct {
	// O idioma do cartão, do PATH do link (ver `og_i18n.go`).
	Lang      string
	Titulo    string
	Descricao string
	Capa      string
	URL       string
	Grande    bool
	Duracao   int
}

// Um HTML mínimo. `html/template` e não concatenação: título e artista vêm do
// Audius, isto é, de terceiro, e vão parar dentro de atributo.
var tmplOG = template.Must(template.New("og").Parse(`<!doctype html>
<html lang="{{.Lang}}">
<head>
<meta charset="utf-8">
<title>{{.Titulo}}</title>
<link rel="canonical" href="{{.URL}}">
<meta property="og:site_name" content="ondas">
<meta property="og:type" content="music.song">
<meta property="og:title" content="{{.Titulo}}">
<meta property="og:description" content="{{.Descricao}}">
<meta property="og:url" content="{{.URL}}">
{{if .Capa}}<meta property="og:image" content="{{.Capa}}">{{end}}
{{if .Duracao}}<meta property="music:duration" content="{{.Duracao}}">{{end}}
<meta name="twitter:card" content="{{if .Grande}}summary_large_image{{else}}summary{{end}}">
<meta name="description" content="{{.Descricao}}">
<meta http-equiv="refresh" content="0;url={{.URL}}">
</head>
<body><a href="{{.URL}}">{{.Titulo}}</a></body>
</html>
`))

func (s *Server) ogFaixa(w http.ResponseWriter, r *http.Request) {
	seg := chi.URLParam(r, "seg")
	id, privado, ok := idDoToken(seg)
	// O idioma chega como `?lang=` porque o nginx o arranca do caminho do
	// link; vazio é pt-BR, que mora na raiz do site.
	fr := frasesDe(r.URL.Query().Get("lang"))
	prefixo := ""
	if fr.Lang != "pt-BR" {
		prefixo = "/" + fr.Lang
	}
	destino := s.cfg.OrigemPWA + prefixo + "/t/" + seg

	// Faixa do acervo que o admin PUBLICOU ganha cartão de verdade: ela é
	// aberta a quem não tem login, então o título não é segredo.
	if privado && ok {
		if d, achou := s.ogDoAcervo(r, seg, fr, destino); achou {
			// Não cacheável além do minuto: a faixa pode deixar de ser pública,
			// e o cartão não deve sobreviver uma hora à decisão.
			s.escreverOG(w, d, false)
			return
		}
	}

	// Faixa do acervo que NÃO é pública: a MESMA resposta para qualquer id,
	// existindo ou não. Um 404 diferenciado já contaria a um estranho que
	// aquele uuid existe — e é por isso que a consulta acima só enxerga faixa
	// `publica` (`PorIDPublica`): privada e inexistente caem aqui juntas.
	if privado || !ok {
		texto := fr.Privada
		if !ok {
			texto = fr.Invalido
			destino = s.cfg.OrigemPWA + prefixo
		}
		w.Header().Set("X-Robots-Tag", "noindex")
		s.escreverOG(w, dadosOG{Lang: fr.Lang, Titulo: "ondas", Descricao: texto, URL: destino}, false)
		return
	}

	// Rota pública que faz chamada externa: sem freio ela vira um proxy de
	// graça para o Audius.
	if s.ogLimiter != nil && !s.ogLimiter.Permitido(clienteIP(r)) {
		s.escreverOG(w, dadosOG{Lang: fr.Lang, Titulo: "ondas", Descricao: fr.SemPrevia, URL: destino}, false)
		return
	}

	faixa, err := s.audius.Faixa(r.Context(), id)
	if err != nil {
		// Nunca 4xx aqui: vários desembrulhadores desistem da prévia em erro,
		// e o resultado seria link cru em vez de cartão genérico.
		if !errors.Is(err, audius.ErrNaoEncontrada) {
			// Erro de rede é nosso problema, não do link; o id não é segredo.
			slog.Warn("prévia de link sem metadados", "id", id, "erro", err)
		}
		s.escreverOG(w, dadosOG{Lang: fr.Lang, Titulo: "ondas", Descricao: fr.SemPrevia, URL: destino}, false)
		return
	}

	descricao := faixa.Artista
	if faixa.Genero != "" {
		descricao += " · #" + faixa.Genero
	}
	if faixa.Duracao > 0 {
		descricao += fmt.Sprintf(" · %d:%02d", faixa.Duracao/60, faixa.Duracao%60)
	}
	s.escreverOG(w, dadosOG{
		Lang:      fr.Lang,
		Titulo:    faixa.Titulo,
		Descricao: descricao,
		Capa:      faixa.Capa,
		URL:       destino,
		Grande:    faixa.Capa != "",
		Duracao:   faixa.Duracao,
	}, true)
}

// ogDoAcervo monta o cartão de uma faixa pública do acervo. `achou` falso é
// "não é pública, não existe, ou não deu para saber" — as três viram o cartão
// mudo de sempre, sem distinção.
func (s *Server) ogDoAcervo(r *http.Request, seg string, fr frasesOG, destino string) (dadosOG, bool) {
	// Sem banco não há o que consultar (é como `servidorOG` monta o teste).
	if s.pool == nil {
		return dadosOG{}, false
	}
	// O token é o uuid sem hífens; `uuid.Parse` aceita as 32 casas direto.
	id, err := uuid.Parse(strings.TrimPrefix(seg, "_"))
	if err != nil {
		return dadosOG{}, false
	}
	t, err := s.tracks.PorIDPublica(r.Context(), id.String())
	if err != nil {
		if !errors.Is(err, acervo.ErrNaoEncontrada) {
			slog.Warn("prévia de faixa pública sem metadados", "erro", err)
		}
		return dadosOG{}, false
	}
	descricao := t.Artist
	if t.DurS > 0 {
		descricao += fmt.Sprintf(" · %d:%02d", t.DurS/60, t.DurS%60)
	}
	d := dadosOG{Lang: fr.Lang, Titulo: t.Title, Descricao: descricao, URL: destino, Duracao: t.DurS}
	if t.ArtKey != "" {
		// A capa é a nossa rota sem sessão, que redireciona para o R2 assinado.
		d.Capa = s.cfg.OrigemPWA + basePublicas + t.ID + "/art"
		d.Grande = true
	}
	return d, true
}

// escreverOG é o único lugar da API que responde cacheável: a prévia é
// pública e não muda. `escreverJSON` força `no-store`, que é o certo para
// todo o resto.
func (s *Server) escreverOG(w http.ResponseWriter, d dadosOG, cacheavel bool) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	if cacheavel {
		w.Header().Set("Cache-Control", "public, max-age=3600")
	} else {
		w.Header().Set("Cache-Control", "public, max-age=60")
	}
	w.WriteHeader(http.StatusOK)
	_ = tmplOG.Execute(w, d)
}
