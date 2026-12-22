package br.com.eletromotosbh;

import br.com.eletromotosbh.agendamento.Agendamento;
import br.com.eletromotosbh.agendamento.AgendamentoRepository;
import br.com.eletromotosbh.auth.SessaoUsuario;
import br.com.eletromotosbh.cliente.Cliente;
import br.com.eletromotosbh.cliente.ClienteRepository;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.mecanico.MecanicoRepository;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import br.com.eletromotosbh.veiculo.Veiculo;
import br.com.eletromotosbh.veiculo.VeiculoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

/**
 * Base dos testes de integração: aplicação completa + PostgreSQL descartável.
 * Cada teste roda numa transação desfeita ao final, então os dados criados
 * aqui não vazam para outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ContainersDeTeste.class)
@Transactional
public abstract class IntegracaoTest {

    protected static final String SENHA_PADRAO = "senha-segura-123";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected UsuarioRepository usuarioRepository;

    @Autowired
    protected MecanicoRepository mecanicoRepository;

    @Autowired
    protected ClienteRepository clienteRepository;

    @Autowired
    protected VeiculoRepository veiculoRepository;

    @Autowired
    protected AgendamentoRepository agendamentoRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    protected Mecanico criarMecanico(String nome) {
        return mecanicoRepository.saveAndFlush(
                new Mecanico(nome, mecanicoRepository.buscarMaiorOrdemRodizio() + 1));
    }

    protected Usuario criarUsuario(PerfilUsuario perfil, Mecanico mecanico) {
        String email = perfil.name().toLowerCase() + "-" + UUID.randomUUID() + "@teste.local";

        return usuarioRepository.saveAndFlush(new Usuario(
                "Usuário " + perfil.name(),
                email,
                passwordEncoder.encode(SENHA_PADRAO),
                perfil,
                mecanico));
    }

    protected Usuario criarUsuario(PerfilUsuario perfil) {
        return criarUsuario(
                perfil,
                perfil == PerfilUsuario.MECANICO ? criarMecanico("Mecânico do usuário") : null);
    }

    protected Cliente criarCliente() {
        return clienteRepository.saveAndFlush(
                new Cliente("Cliente de teste", "31999990000", null, null, null));
    }

    protected Veiculo criarVeiculo(Cliente cliente) {
        return veiculoRepository.saveAndFlush(
                new Veiculo(cliente, "Scooter Elétrica", "Marca", "Modelo", "Preta", null));
    }

    protected Agendamento criarAgendamento(Veiculo veiculo, Mecanico mecanico) {
        return agendamentoRepository.saveAndFlush(new Agendamento(
                veiculo,
                mecanico,
                LocalDate.now(),
                LocalTime.of(9, 0),
                "Não liga"));
    }

    /**
     * Simula uma sessão já autenticada do usuário informado, equivalente à criada
     * pelo login. As permissões efetivas continuam vindo do banco a cada requisição.
     */
    protected RequestPostProcessor como(Usuario usuario) {
        return sessaoDe(usuario, usuario.getPerfil().name());
    }

    /** Sessão do usuário alegando o perfil informado (para testar que o banco prevalece). */
    protected RequestPostProcessor sessaoDe(Usuario usuario, String perfilAlegado) {
        RequestPostProcessor autenticacao = user(usuario.getEmail()).roles(perfilAlegado);

        return request -> {
            MockHttpServletRequest autenticada = autenticacao.postProcessRequest(request);
            SessaoUsuario.vincular(autenticada.getSession(), usuario);
            return autenticada;
        };
    }
}
