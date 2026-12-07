package helplixo.web;

import java.io.IOException;

/** O corpo do pedido passou do limite do FiltroDeProtecao enquanto era lido. Vira 413 no TratadorDeErros. */
public class CorpoGrandeException extends IOException {
    public CorpoGrandeException() {
        super("O texto enviado é grande demais.");
    }
}
