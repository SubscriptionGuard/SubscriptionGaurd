package com.tfmhntspn.subguard.adapters;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.ItemSubscriptionChoiceBinding;
import com.tfmhntspn.subguard.models.Subscription;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SubscriptionChoiceAdapter
        extends RecyclerView.Adapter<SubscriptionChoiceAdapter.Holder> {

    public interface OnSelected {
        void select(Subscription subscription);
    }

    private final List<Subscription> items = new ArrayList<>();

    private final OnSelected listener;
    private String selectedId;

    public void selectById(String id) {
        selectedId = id;
        notifyDataSetChanged();
    }

    public SubscriptionChoiceAdapter(OnSelected listener) {
        this.listener = listener;
    }

    public void update(List<Subscription> data) {

        items.clear();
        items.addAll(data);

        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType) {

        return new Holder(
                ItemSubscriptionChoiceBinding.inflate(
                        LayoutInflater.from(parent.getContext()),
                        parent,
                        false));
    }

    @Override
    public void onBindViewHolder(
            @NonNull Holder holder,
            int position) {

        Subscription subscription = items.get(position);

        boolean selected =
                subscription.getId() != null
                        && subscription.getId().equals(selectedId);

        holder.binding.tvSubscriptionName.setText(
                subscription.getName());

        holder.binding.tvSubscriptionDetails.setText(
                (subscription.getCategory() == null
                        ? "Subscription"
                        : subscription.getCategory())
                        + " · "
                        + (subscription.getBillingCycle() == null
                        ? "Recurring"
                        : subscription.getBillingCycle()));

        holder.binding.tvSubscriptionCost.setText(
                String.format(
                        Locale.US,
                        "$%.2f",
                        subscription.getCost()));

        holder.binding.rbSubscriptionSelected.setChecked(selected);


        holder.binding.getRoot().setBackgroundResource(
                selected
                        ? R.drawable.bg_subscription_selected
                        : R.drawable.bg_card_rounded);

        holder.binding.getRoot().setOnClickListener(v -> {

            selectedId = subscription.getId();

            notifyDataSetChanged();

            listener.select(subscription);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {

        final ItemSubscriptionChoiceBinding binding;

        Holder(ItemSubscriptionChoiceBinding binding) {

            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
