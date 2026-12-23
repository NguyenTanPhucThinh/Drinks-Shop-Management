package com.uitdrinkapp.app.ui.common;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.function.Consumer;
import java.util.function.IntFunction;

/** Swipe a row left or right to delete it. Rows whose id is empty (headers) do not move. */
public final class SwipeToDelete {
    private SwipeToDelete() { }

    public static void attach(RecyclerView list, IntFunction<String> idAt, Consumer<String> delete) {
        new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                                            @NonNull RecyclerView.ViewHolder to) {
                return false;
            }

            @Override public int getSwipeDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder holder) {
                return idAt.apply(holder.getBindingAdapterPosition()).isEmpty() ? 0 : super.getSwipeDirs(rv, holder);
            }

            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
                String id = idAt.apply(holder.getBindingAdapterPosition());
                if (!id.isEmpty()) delete.accept(id);
            }
        }).attachToRecyclerView(list);
    }
}
