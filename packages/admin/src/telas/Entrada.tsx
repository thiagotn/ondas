import { useState, type FormEvent } from 'react';
import { api, ErroDaApi } from '../api';
import { t } from '../i18n';
import { Preferencias } from '../ui';

/**
 * A entrada: o token de admin.
 *
 * O formulário é desenhado para o gerenciador de senhas do navegador: um campo
 * de usuário fixo (`admin`, escondido — o token não tem identidade, mas o
 * gerenciador precisa de um rótulo para a entrada) e o token como
 * `current-password`. Era `autocomplete="off"`, e isso obrigava a ir buscar o
 * token fora do navegador a cada sessão vencida.
 *
 * O PAINEL continua sem guardar nada: o token fica só no estado deste
 * formulário até o servidor responder; o que sobra depois é o cookie, que
 * script nenhum lê. Quem guarda, se a pessoa aceitar, é o navegador.
 */
export function Entrada({ aoEntrar }: { aoEntrar: () => void }) {
  const [token, setToken] = useState('');
  const [erro, setErro] = useState<string | null>(null);
  const [ocupado, setOcupado] = useState(false);

  const enviar = async (e: FormEvent) => {
    e.preventDefault();
    if (!token.trim() || ocupado) return;
    setOcupado(true);
    setErro(null);
    try {
      await api.entrar(token.trim());
      setToken('');
      aoEntrar();
    } catch (err) {
      if (err instanceof ErroDaApi && err.status === 401) setErro(t('entrada.tokenInvalido'));
      else if (err instanceof ErroDaApi && err.status === 429)
        setErro(t('entrada.muitasTentativas'));
      else setErro(err instanceof Error ? err.message : t('entrada.naoDeu'));
    } finally {
      setOcupado(false);
    }
  };

  return (
    <form className="entrada" onSubmit={(e) => void enviar(e)}>
      {/* Antes de entrar também: quem não lê português precisa trocar o idioma
          justamente aqui. */}
      <div className="entrada-prefs">
        <Preferencias />
      </div>
      <h1>
        <span className="destaque">ondas</span> admin
      </h1>
      <p className="mudo">{t('entrada.explica')}</p>
      <input type="text" name="username" autoComplete="username" value="admin" readOnly hidden />
      <label className="campo">
        <span className="rotulo">{t('entrada.token')}</span>
        <input
          type="password"
          name="password"
          value={token}
          onChange={(e) => setToken(e.target.value)}
          autoComplete="current-password"
          autoCapitalize="off"
          spellCheck={false}
          autoFocus
          aria-label={t('entrada.tokenRotulo')}
        />
      </label>
      {erro && (
        <p className="erro" role="alert">
          {erro}
        </p>
      )}
      <button type="submit" className="primario" disabled={!token.trim() || ocupado}>
        {ocupado ? t('entrada.entrando') : t('entrada.entrar')}
      </button>
    </form>
  );
}
