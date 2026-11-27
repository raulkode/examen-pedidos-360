package com.pedidos360.orders.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pedidos360.orders.model.EstadoPedido;
import com.pedidos360.orders.model.Pedido;
import com.pedidos360.orders.repository.PedidoRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StockResultProcessorTest {

    private final PedidoRepository repositorio = mock(PedidoRepository.class);
    private final StockResultProcessor processor = new StockResultProcessor(repositorio, new ObjectMapper());

    private Pedido aceptadoSinConfirmar() {
        Pedido pedido = Pedido.builder().id(5L).estado(EstadoPedido.ACEPTADO).stockConfirmado(false).build();
        when(repositorio.findById(5L)).thenReturn(Optional.of(pedido));
        return pedido;
    }

    private static String resultado(String tipo) {
        return "{\"eventId\":\"res-pedido-5\",\"tipo\":\"" + tipo
                + "\",\"pedidoId\":5,\"motivo\":\"sin unidades\"}";
    }

    @Test
    void stockRechazadoCancelaElPedido() throws Exception {
        Pedido pedido = aceptadoSinConfirmar();

        processor.procesar(resultado("StockRechazado"));

        assertThat(pedido.getEstado()).isEqualTo(EstadoPedido.CANCELADO);
        assertThat(pedido.getMotivoCancelacion()).contains("sin unidades");
    }

    @Test
    void unaConfirmacionRepetidaSoloSeGuardaUnaVez() throws Exception {
        Pedido pedido = aceptadoSinConfirmar();

        processor.procesar(resultado("StockDescontado"));
        processor.procesar(resultado("StockDescontado"));

        assertThat(pedido.getStockConfirmado()).isTrue();
        verify(repositorio, times(1)).save(pedido);
    }
}
