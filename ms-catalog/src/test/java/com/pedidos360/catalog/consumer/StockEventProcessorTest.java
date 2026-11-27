package com.pedidos360.catalog.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pedidos360.catalog.events.EventPublisher;
import com.pedidos360.catalog.model.EventoProcesado;
import com.pedidos360.catalog.repository.EventoProcesadoRepository;
import com.pedidos360.catalog.service.CatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StockEventProcessorTest {

    private final CatalogService catalogService = mock(CatalogService.class);
    private final EventoProcesadoRepository repositorio = mock(EventoProcesadoRepository.class);
    private final EventPublisher publisher = mock(EventPublisher.class);
    private final StockEventProcessor processor = new StockEventProcessor(catalogService, repositorio, publisher,
            mock(PlatformTransactionManager.class), new ObjectMapper());

    @Test
    void unEventoRepetidoNoDescuentaElStockOtraVez() throws Exception {
        when(repositorio.findById("pedido-1")).thenReturn(Optional.of(EventoProcesado.builder()
                .eventId("pedido-1").pedidoId(1L).resultado(EventoProcesado.DESCONTADO).build()));

        processor.procesar("""
                {"eventId":"pedido-1","tipo":"PedidoAceptado","version":1,"pedidoId":1,
                 "items":[{"productoId":7,"cantidad":2}]}""");

        verifyNoInteractions(catalogService);
        verify(publisher).publicar(eq("StockDescontado"), contains("res-pedido-1"));
    }

    @Test
    void unEventoSinItemsEsInvalido() {
        assertThatThrownBy(() -> processor.procesar("{\"eventId\":\"pedido-2\",\"pedidoId\":2,\"items\":[]}"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(catalogService, publisher);
    }
}
