package httpapi

import (
	"log/slog"
	"net/http"

	"github.com/thiagotn/ondas/api/internal/acervo"
)

// Faixas públicas: o que o acervo abre a quem NÃO TEM LOGIN (migração 0016).
//
// Moram em `/api/publicas`, fora de `/api/acervo`, de propósito. O grupo do
// acervo tem uma regra que cabe numa frase — sem sessão, nada abre — e
// `TestSemCookieNemTokenOAcervoNaoAbre` a trava. Uma "sessão opcional" lá
// dentro trocaria essa frase por "depende da faixa", e a próxima rota posta no
// grupo herdaria a porta aberta sem ninguém decidir. Aqui a regra também cabe
// numa frase: só o que está marcado `publica`, e só para ouvir.
//
// O que decide é a consulta (`condicaoPublica`), não um `if`: faixa privada e
// faixa inexistente dão a mesma resposta.

const basePublicas = "/api/publicas/"

func (s *Server) listarPublicas(w http.ResponseWriter, r *http.Request) {
	faixas, err := s.tracks.ListarPublicas(r.Context())
	if err != nil {
		slog.Error("listar públicas", "erro", err)
		escreverErro(w, http.StatusInternalServerError, "não foi possível ler o acervo")
		return
	}
	saida := make([]trackJSON, 0, len(faixas))
	for _, v := range faixas {
		j := paraJSONEm(v.Track, basePublicas)
		// O dono vai SEMPRE, ao contrário da listagem do acervo: aqui não há
		// "eu" para a faixa ser minha, e é a presença do nome que faz a PWA
		// tratá-la como faixa de outra pessoa (sem apagar, sem `--acervo`).
		// Nome de exibição, nunca e-mail — a mesma régua de `trackJSON.Owner`.
		j.Owner = v.DonoNome
		saida = append(saida, j)
	}
	escreverJSON(w, http.StatusOK, map[string]any{"tracks": saida})
}

func (s *Server) publicaPorID(r *http.Request, id string) (*acervo.Track, error) {
	return s.tracks.PorIDPublica(r.Context(), id)
}

func (s *Server) audioPublico(w http.ResponseWriter, r *http.Request) {
	s.redirecionarAudio(w, r, s.publicaPorID)
}

func (s *Server) artePublica(w http.ResponseWriter, r *http.Request) {
	s.redirecionarArte(w, r, s.publicaPorID)
}
