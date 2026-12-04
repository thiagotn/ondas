// Package acervo guarda as faixas próprias e a fila de ingestão.
package acervo

import (
	"context"
	"errors"
	"fmt"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

var ErrNaoEncontrada = errors.New("faixa não encontrada")

// MensagemRepetida é a frase da recusa por repetição (migração 0014), a mesma
// na resposta da API e na linha do job. Fixa, sem o título da faixa: é ela que
// vira código (`faixa_repetida`) na hora de servir o status do job, e a PWA
// traduz pelo código.
const MensagemRepetida = "esta faixa já está no acervo"

type Track struct {
	ID        string
	UserID    string
	Title     string
	Artist    string
	Genre     string
	DurS      int
	AudioKey  string
	AudioType string
	SizeBytes int64
	// Vazios quando o arquivo não trazia capa embutida.
	ArtKey      string
	ArtThumbKey string
	// Forma de onda medida na ingestão. Vazia nas faixas anteriores a ela e
	// nas que o ffmpeg não conseguiu medir.
	Peaks string
	// `privada`, `todos` (migração 0007) ou `publica` (0016). `todos` é regra
	// viva: vale para qualquer conta, inclusive as criadas depois da
	// publicação. `publica` vale também para quem não tem login.
	Visibilidade string
	CreatedAt    time.Time
}

// Visivel é uma faixa que ESTE usuário pode ouvir, com as duas coisas que só
// fazem sentido em relação a ele — e que por isso não são colunas da linha.
//
// Existe separada de `Track` porque `Criar`, `PorID` e `Remover` falam da linha
// em si, sem ninguém na frente dela; só a listagem precisa responder "é minha?"
// e "de quem é?".
type Visivel struct {
	Track
	// Nome de exibição do dono (`users.name`). Preenchido sempre, inclusive
	// quando a faixa é minha — quem decide o que mostrar é o handler.
	DonoNome string
	Minha    bool
}

type Tracks struct{ pool *pgxpool.Pool }

func NewTracks(pool *pgxpool.Pool) *Tracks { return &Tracks{pool: pool} }

const colunas = `id, user_id, title, artist, genre, duration_s, audio_key, audio_type,
	size_bytes, coalesce(art_key, ''), coalesce(art_thumb_key, ''), coalesce(peaks, ''),
	visibilidade, created_at`

// condicaoAudivel é o direito de OUVIR, e `$1` é sempre o usuário.
//
// Existe como fragmento único porque dois caminhos precisam dele — a listagem e
// o redirect assinado de `audio`/`arte` — e eles não podem divergir: uma faixa
// que aparece na lista e não toca, ou que toca sem aparecer, são os dois bugs
// que uma segunda cópia desta regra produziria.
//
// NÃO É o direito de MEXER. Apagar e compartilhar continuam exigindo ser o
// dono, e é de propósito que `PorID` e `Remover` não usem isto: é de lá que vem,
// sem código nenhum, "o destinatário não apaga a faixa de quem compartilhou".
//
// Os nomes vêm qualificados com `tracks.` para o fragmento poder entrar em
// consulta com subconsulta sem ambiguidade.
const condicaoAudivel = `(tracks.user_id = $1
		OR tracks.visibilidade IN ('todos', 'publica')
		OR EXISTS (SELECT 1 FROM track_shares s
		            WHERE s.track_id = tracks.id AND s.user_id = $1))`

func scan(row pgx.Row) (*Track, error) {
	var t Track
	err := row.Scan(&t.ID, &t.UserID, &t.Title, &t.Artist, &t.Genre, &t.DurS,
		&t.AudioKey, &t.AudioType, &t.SizeBytes, &t.ArtKey, &t.ArtThumbKey, &t.Peaks,
		&t.Visibilidade, &t.CreatedAt)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrNaoEncontrada
	}
	if err != nil {
		return nil, err
	}
	return &t, nil
}

// Listar devolve tudo que este usuário pode ouvir: as dele, as marcadas `todos`
// ou `publica` e as que lhe foram concedidas.
//
// O dono vem por SUBCONSULTA e não por JOIN de propósito. `tracks` e `users`
// têm `id` e `created_at` com o mesmo nome, então um JOIN obrigaria a qualificar
// a lista inteira e `colunas` deixaria de ser reusável aqui — duas listas de
// colunas para a mesma tabela é como elas divergem em silêncio. A subconsulta é
// uma busca por chave primária, e custa nada.
func (r *Tracks) Listar(ctx context.Context, userID string) ([]Visivel, error) {
	linhas, err := r.pool.Query(ctx, `
		SELECT `+colunas+`,
		       coalesce((SELECT u.name FROM users u WHERE u.id = tracks.user_id), ''),
		       tracks.user_id = $1
		  FROM tracks
		 WHERE `+condicaoAudivel+`
		 ORDER BY created_at DESC`, userID)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()

	saida := []Visivel{}
	for linhas.Next() {
		var v Visivel
		t := &v.Track
		if err := linhas.Scan(&t.ID, &t.UserID, &t.Title, &t.Artist, &t.Genre, &t.DurS,
			&t.AudioKey, &t.AudioType, &t.SizeBytes, &t.ArtKey, &t.ArtThumbKey, &t.Peaks,
			&t.Visibilidade, &t.CreatedAt, &v.DonoNome, &v.Minha); err != nil {
			return nil, err
		}
		saida = append(saida, v)
	}
	return saida, linhas.Err()
}

// PorID filtra por usuário na própria consulta: a autorização não pode ficar
// num `if` depois da leitura, senão um id de outro dono vaza metadados antes da
// checagem.
//
// É o direito de MEXER — só o dono. Para tocar, ver `PorIDAudivel`.
func (r *Tracks) PorID(ctx context.Context, userID, id string) (*Track, error) {
	return scan(r.pool.QueryRow(ctx,
		`SELECT `+colunas+` FROM tracks WHERE id = $1 AND user_id = $2`, id, userID))
}

// PorIDAudivel é o `PorID` do direito de OUVIR, e é o que `audio` e `arte`
// usam. Com `PorID` ali, a faixa compartilhada apareceria na lista e morreria
// num 404 ao tocar.
func (r *Tracks) PorIDAudivel(ctx context.Context, userID, id string) (*Track, error) {
	return scan(r.pool.QueryRow(ctx,
		`SELECT `+colunas+` FROM tracks WHERE tracks.id = $2 AND `+condicaoAudivel,
		userID, id))
}

// condicaoPublica é o direito de ouvir de quem NÃO TEM CONTA. Não há `$1`: sem
// usuário, a única coisa que abre uma faixa é ela ter sido publicada.
//
// Fragmento único pelo mesmo motivo de `condicaoAudivel` — a lista do visitante
// e o redirect assinado dele não podem divergir.
const condicaoPublica = `tracks.visibilidade = 'publica'`

// ListarPublicas devolve as faixas abertas a qualquer pessoa. `Minha` sai
// sempre falso: não há ninguém na frente da lista para ser dono dela.
func (r *Tracks) ListarPublicas(ctx context.Context) ([]Visivel, error) {
	linhas, err := r.pool.Query(ctx, `
		SELECT `+colunas+`,
		       coalesce((SELECT u.name FROM users u WHERE u.id = tracks.user_id), '')
		  FROM tracks
		 WHERE `+condicaoPublica+`
		 ORDER BY created_at DESC`)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()

	saida := []Visivel{}
	for linhas.Next() {
		var v Visivel
		t := &v.Track
		if err := linhas.Scan(&t.ID, &t.UserID, &t.Title, &t.Artist, &t.Genre, &t.DurS,
			&t.AudioKey, &t.AudioType, &t.SizeBytes, &t.ArtKey, &t.ArtThumbKey, &t.Peaks,
			&t.Visibilidade, &t.CreatedAt, &v.DonoNome); err != nil {
			return nil, err
		}
		saida = append(saida, v)
	}
	return saida, linhas.Err()
}

// PorIDPublica é o `PorIDAudivel` de quem não tem conta. Faixa que não é
// `publica` devolve `ErrNaoEncontrada`, igual à que não existe: um estranho não
// aprende, pela diferença entre as respostas, que aquele uuid é de alguém.
func (r *Tracks) PorIDPublica(ctx context.Context, id string) (*Track, error) {
	return scan(r.pool.QueryRow(ctx,
		`SELECT `+colunas+` FROM tracks WHERE tracks.id = $1 AND `+condicaoPublica, id))
}

// DefinirVisibilidadePeloAdmin grava qualquer um dos três degraus, em faixa de
// qualquer conta. É o ÚNICO caminho que escreve `publica`.
//
// Sem filtro de dono, ao contrário de tudo mais neste arquivo: quem chama é o
// painel, que já passou por `exigirAdmin`. Devolve o título para o registro de
// eventos, e a visibilidade ANTERIOR para ele dizer de onde a faixa saiu.
func (r *Tracks) DefinirVisibilidadePeloAdmin(ctx context.Context, id, vis string) (titulo, anterior string, err error) {
	err = r.pool.QueryRow(ctx, `
		UPDATE tracks t SET visibilidade = $2
		  FROM (SELECT id, visibilidade FROM tracks WHERE id = $1 FOR UPDATE) antes
		 WHERE t.id = antes.id
		RETURNING t.title, antes.visibilidade`, id, vis).Scan(&titulo, &anterior)
	if errors.Is(err, pgx.ErrNoRows) {
		return "", "", ErrNaoEncontrada
	}
	if err != nil {
		return "", "", fmt.Errorf("admin: visibilidade: %w", err)
	}
	return titulo, anterior, nil
}

type Nova struct {
	ID          string
	UserID      string
	Title       string
	Artist      string
	Genre       string
	DurS        int
	AudioKey    string
	AudioType   string
	SizeBytes   int64
	ArtKey      string
	ArtThumbKey string
	// Soma das duas capas, em bytes (migração 0012). O áudio já tinha
	// `SizeBytes`; sem isto a ocupação da conta ficava menor que a do bucket.
	ArtBytes int64
	Peaks    string
	// Vazia vira `privada` no SQL: o worker só a preenche quando o pedido de
	// ingestão disse `para: todos`.
	Visibilidade string
	// O que identifica a faixa para a recusa de repetida (migração 0014): o
	// SHA-256 do arquivo, e o link de onde ela veio. Vazios viram NULL.
	AudioSHA256 string
	OrigemURL   string
}

func (r *Tracks) Criar(ctx context.Context, n Nova) (*Track, error) {
	// Strings vazias viram NULL: a coluna de capa é opcional e `''` como key
	// seria um caminho inválido esperando para ser usado.
	var art, thumb, picos *string
	if n.ArtKey != "" {
		art = &n.ArtKey
	}
	if n.ArtThumbKey != "" {
		thumb = &n.ArtThumbKey
	}
	if n.Peaks != "" {
		picos = &n.Peaks
	}
	var sha, origem *string
	if n.AudioSHA256 != "" {
		sha = &n.AudioSHA256
	}
	if n.OrigemURL != "" {
		origem = &n.OrigemURL
	}
	// `nullif(…, '')` deixa o DEFAULT da coluna valer quando ninguém escolheu
	// visibilidade — e o default é `privada`, de modo que um campo esquecido no
	// caminho da ingestão nunca publica faixa por acidente.
	return scan(r.pool.QueryRow(ctx, `
		INSERT INTO tracks (id, user_id, title, artist, genre, duration_s,
		                    audio_key, audio_type, size_bytes, art_key, art_thumb_key, peaks,
		                    visibilidade, art_bytes, audio_sha256, origem_url)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12,
		        coalesce(nullif($13, ''), 'privada'), $14, $15, $16)
		RETURNING `+colunas,
		n.ID, n.UserID, n.Title, n.Artist, n.Genre, n.DurS,
		n.AudioKey, n.AudioType, n.SizeBytes, art, thumb, picos, n.Visibilidade, n.ArtBytes,
		sha, origem))
}

// Repetida diz se esta conta já tem ESTA faixa, e devolve a que tem.
//
// "Esta" é uma de duas coisas (migração 0014): o mesmo arquivo, byte a byte, ou
// o mesmo link de origem. Critério vazio não casa com nada — uma faixa sem hash
// não é "igual" a outra sem hash.
//
// É por DONO: duas contas podem ter a mesma faixa, e a de uma não impede a da
// outra. E é contra a tabela de faixas, não a de jobs: apagada a faixa, o hash
// e a origem somem com a linha, e ela pode voltar.
func (r *Tracks) Repetida(ctx context.Context, dono, sha256, origemURL string) (*Track, error) {
	if sha256 == "" && origemURL == "" {
		return nil, ErrNaoEncontrada
	}
	return scan(r.pool.QueryRow(ctx, `
		SELECT `+colunas+` FROM tracks
		 WHERE user_id = $1
		   AND (($2 <> '' AND audio_sha256 = $2) OR ($3 <> '' AND origem_url = $3))
		 ORDER BY created_at
		 LIMIT 1`, dono, sha256, origemURL))
}

// IDsDoDono lista os ids das faixas que PERTENCEM a esta conta — só as dela,
// sem as compartilhadas nem as de `todos`. É o que a exclusão da conta percorre
// para apagar cada faixa com a sua limpeza (R2, curtidas, playlists, histórico).
func (r *Tracks) IDsDoDono(ctx context.Context, userID string) ([]string, error) {
	linhas, err := r.pool.Query(ctx, `SELECT id FROM tracks WHERE user_id = $1`, userID)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()

	ids := []string{}
	for linhas.Next() {
		var id string
		if err := linhas.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, linhas.Err()
}

// Remover apaga a linha e devolve o que foi apagado, para que quem chamou
// saiba quais objetos limpar no R2.
func (r *Tracks) Remover(ctx context.Context, userID, id string) (*Track, error) {
	t, err := scan(r.pool.QueryRow(ctx,
		`DELETE FROM tracks WHERE id = $1 AND user_id = $2 RETURNING `+colunas, id, userID))
	if err != nil {
		return nil, fmt.Errorf("remover faixa: %w", err)
	}
	return t, nil
}
