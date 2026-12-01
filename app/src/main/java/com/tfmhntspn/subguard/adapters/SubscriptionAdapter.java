
package com.tfmhntspn.subguard.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.models.Subscription;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.tfmhntspn.subguard.utils.SubscriptionColorHelper;
import androidx.core.content.ContextCompat;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
public class SubscriptionAdapter
        extends RecyclerView.Adapter<SubscriptionAdapter.SubscriptionViewHolder> {

    public interface OnSubscriptionClickListener {
        void onSubscriptionClick(Subscription subscription);
    }

    private final List<Subscription> subscriptions = new ArrayList<>();
    private final OnSubscriptionClickListener listener;

    public SubscriptionAdapter(OnSubscriptionClickListener listener) {
        this.listener = listener;
    }

    public void setSubscriptions(List<Subscription> updatedSubscriptions) {
        subscriptions.clear();
        subscriptions.addAll(updatedSubscriptions);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public SubscriptionViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_subscription, parent, false);

        return new SubscriptionViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull SubscriptionViewHolder holder, int position) {

        Subscription subscription = subscriptions.get(position);

        String name = subscription.getName() != null
                ? subscription.getName().trim() : "";

        String badge = name.isEmpty()
                ? "?"
                : name.substring(0, 1).toUpperCase(Locale.ROOT);

        holder.serviceBadge.setText(badge);

        // Apply the subscription's brand colour
        SubscriptionColorHelper.applyBadgeStyle(
                holder.serviceBadge, name
        );

        holder.serviceName.setText(name);

        String renewalDate = subscription.getNextRenewalDate();

        bindRenewalDate(holder, renewalDate);

        String currency = subscription.getCurrency() != null
                ? subscription.getCurrency() : "CAD";

        holder.cost.setText(String.format(
                Locale.CANADA,
                "$%.2f %s",
                subscription.getCost(),
                currency
        ));

        String cycle = subscription.getBillingCycle() != null
                ? subscription.getBillingCycle() : "Monthly";

        holder.billingCycle.setText(cycle);

        holder.itemView.setOnClickListener(v ->
                listener.onSubscriptionClick(subscription));
    }

    private void bindRenewalDate(
            SubscriptionViewHolder holder, String renewalDate) {

        // Reset the status when a card is reused
        holder.renewalStatus.setVisibility(View.GONE);
        holder.renewalStatus.setText("");

        if (renewalDate == null || renewalDate.trim().isEmpty()) {
            holder.renewalDate.setText("Renewal date unavailable");
            return;
        }

        try {
            LocalDate nextRenewal = LocalDate.parse(renewalDate.trim());
            LocalDate today = LocalDate.now();

            DateTimeFormatter formatter =
                    DateTimeFormatter.ofPattern(
                            "MMM d, yyyy", Locale.CANADA
                    );

            holder.renewalDate.setText(
                    "Renews " + nextRenewal.format(formatter)
            );

            long daysUntilRenewal = ChronoUnit.DAYS.between(
                    today, nextRenewal
            );

            if (daysUntilRenewal < 0) {

                showRenewalStatus(
                        holder,
                        "Renewal date passed",
                        R.color.danger_red
                );

            } else if (daysUntilRenewal == 0) {

                showRenewalStatus(
                        holder,
                        "Renews today",
                        R.color.danger_red
                );

            } else if (daysUntilRenewal == 1) {

                showRenewalStatus(
                        holder,
                        "Renews tomorrow",
                        R.color.warning_amber
                );

            } else if (daysUntilRenewal <= 7) {

                showRenewalStatus(
                        holder,
                        "In " + daysUntilRenewal + " days",
                        R.color.warning_amber
                );
            }

        } catch (DateTimeParseException e) {

            holder.renewalDate.setText("Renewal date unavailable");
        }
    }

    private void showRenewalStatus(
            SubscriptionViewHolder holder,
            String message,
            int colorRes) {

        holder.renewalStatus.setText(message);

        holder.renewalStatus.setTextColor(
                ContextCompat.getColor(
                        holder.itemView.getContext(),
                        colorRes
                )
        );

        holder.renewalStatus.setVisibility(View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return subscriptions.size();
    }

    static class SubscriptionViewHolder extends RecyclerView.ViewHolder {

        TextView serviceBadge;
        TextView serviceName;
        TextView renewalDate;
        TextView renewalStatus;
        TextView cost;
        TextView billingCycle;

        public SubscriptionViewHolder(@NonNull View itemView) {
            super(itemView);

            serviceBadge = itemView.findViewById(R.id.tv_service_badge);
            serviceName = itemView.findViewById(R.id.tv_service_name);
            renewalDate = itemView.findViewById(R.id.tv_renewal_date);
            renewalStatus = itemView.findViewById(R.id.tv_renewal_status);
            cost = itemView.findViewById(R.id.tv_subscription_cost);
            billingCycle = itemView.findViewById(R.id.tv_billing_cycle);
        }
    }
}
