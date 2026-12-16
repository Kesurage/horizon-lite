/*
 * Copyright (c) 2006-2024 LOVE Development Team
 *
 * This software is provided 'as-is', without any express or implied
 * warranty.  In no event will the authors be held liable for any damages
 * arising from the use of this software.
 *
 * Permission is granted to anyone to use this software for any purpose,
 * including commercial applications, and to alter it and redistribute it
 * freely, subject to the following restrictions:
 *
 * 1. The origin of this software must not be misrepresented; you must not
 *    claim that you wrote the original software. If you use this software
 *    in a product, an acknowledgment in the product documentation would be
 *    appreciated but is not required.
 * 2. Altered source versions must be plainly marked as such, and must not be
 *    misrepresented as being the original software.
 * 3. This notice may not be removed or altered from any source distribution.
 */

package org.love2d.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.io.File;

/**
 * CodeLove (versao alterada do LOVE para Android).
 *
 * Esta tela nao aparece mais: o app agora abre direto na area de trabalho
 * (painel de arquivos + area do jogo), que vive dentro da GameActivity.
 * Aqui so garantimos que a pasta de projetos exista e passamos adiante.
 * O tema "NoDisplay" do manifesto evita qualquer piscada de tela cinza.
 */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        File games = getExternalFilesDir("games");
        if (games != null) {
            if (!games.isDirectory()) {
                games.mkdirs();
            }
        }

        // Reuse the existing editor in this task instead of creating a second workspace.
        Intent editor = new Intent(this, EditorActivity.class);
        editor.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(editor);
        overridePendingTransition(0, 0);
        finish();
    }
}
